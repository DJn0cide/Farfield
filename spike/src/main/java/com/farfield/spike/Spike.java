package com.farfield.spike;

import org.lwjgl.system.MemoryUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** Draws captured views both ways, times them and checks that they show the same (docs/drawing-test.md). */
public final class Spike {
    static final int W = 1707, H = 960;          // what FSR Quality draws for 1440p
    static final float RADIUS = 398000;

    public static void main(String[] args) throws Exception {
        Map<String, String> a = new HashMap<>(Map.of("views", "origin,south,mountain", "half", "8,4", "runs", "60", "near", "192", "triangles", "true", "yaws", "4"));
        for (String s : args) a.put(s.split("=")[0], s.split("=")[1]);
        int runs = Integer.parseInt(a.get("runs")), yaws = Integer.parseInt(a.get("yaws"));
        boolean both = a.get("triangles").equals("true");
        String code = new String(Spike.class.getResourceAsStream("/far.comp").readAllBytes(), StandardCharsets.UTF_8);
        try (Gpu g = new Gpu()) {
            System.out.println(g.name + ", " + W + " x " + H);
            long mask = g.pipeline(code, "RAYS=0");
            long[][] pipes = new long[2][4];
            for (int r = 1; r < 4; r++) { pipes[0][r] = g.pipeline(code, "RAYS=" + r); if (both) pipes[1][r] = g.pipeline(code, "RAYS=" + r, "TRIANGLES"); }
            Gpu.Buf params = g.buffer(1024, 1), image = g.buffer(W * H * 4L, 0), depth = g.buffer(W * H * 4L, 0), near = g.buffer(W * H * 4L, 0), stats = g.buffer(W * H * 4L, 0);
            long cut = g.pipeline(code, "RAYS=2", "SHADOW_REACH=16384");   // traced shadows to a quarter of the distance only
            for (String view : a.get("views").split(",")) for (String half : a.get("half").split(",")) {
                Scene s = Scene.load(Path.of("captures", view + ".view"), Integer.parseInt(half));
                long before = Arrays.stream(s.tiles).mapToLong(t -> t.run.length).sum(), after = s.trim();
                Columns c = new Columns(g, s);
                System.out.printf("%n== %s, full detail to %d blocks: %d tiles, %.1f M columns, runs %.1f M (%.1f M seen), highest %d%n   columns: %.0f MB%n", view, s.half * 64, s.tiles.length,
                        s.tiles.length * 4096 / 1e6, before / 1e6, after / 1e6, c.highest, c.bytes() / 1048576.0);
                Triangles t = null;
                if (both) {
                    long quads = s.mesh();
                    t = new Triangles(g, s);
                    System.out.printf("   triangles: %.1f M quads, %.0f MB (%.0f before packing), built in %.0f ms of GPU time%n", quads / 1e6, t.bytes() / 1048576.0, t.looseBytes / 1048576.0, t.buildMs);
                }
                int ground = s.highest(s.px, s.pz);
                float[][] eyes = {{ground + 2, 0}, {ground + 60, -8}, {Math.max(ground, 63) + Float.parseFloat(a.getOrDefault("fly", "300")), a.containsKey("fly") ? -5 : -20}};
                String[] names = {"standing", "tower", "flying"};
                for (int e = 0; e < 3; e++) {
                    double[][] sum = new double[4][4], worst = new double[4][4];     // columns flat, columns curved, triangles flat; rays
                    double share = 0, mean = 0, wrong = 0, bounce = 0;
                    int longest = 0;
                    for (int y = 0; y < yaws; y++) {
                        double yaw = Math.toRadians(30 + 360.0 / yaws * y), pitch = Math.toRadians(eyes[e][1]);
                        int[][] seen = new int[2][];
                        for (int way = 0; way < (both ? 3 : 2); way++) {
                            put(params, s, c, t, image, depth, near, stats, eyes[e][0], yaw, pitch, way == 1 ? 1 / (2 * RADIUS) : 0, Float.parseFloat(a.get("near")));
                            g.now(cb -> { g.dispatch(cb, mask, params.address(), W, H); Gpu.barrier(cb); });
                            for (int r = 1; r < 4; r++) {
                                double ms = g.time(pipes[way == 2 ? 1 : 0][r], params.address(), W, H, runs);
                                sum[way][r] += ms / yaws; worst[way][r] = Math.max(worst[way][r], ms);
                                if (r == 1 && way != 1) seen[way == 0 ? 0 : 1] = g.read(depth, W * H);
                                if (r == 3 && way == 1) {
                                    int[] st = g.read(stats, W * H);
                                    long all = 0; int n = 0, cap = 0;
                                    for (int v : st) if (v > 0) { all += v; n++; if (v > 2000) cap++; }
                                    bounce += (double) all / Math.max(1, n) / yaws;
                                    if (cap > 0) System.out.println("   " + cap + " pixels over 2000 steps");
                                }
                                if (r == 1 && way == 1) {
                                    int[] st = g.read(stats, W * H);
                                    long all = 0; int n = 0;
                                    for (int v : st) if (v > 0) { all += v; n++; longest = Math.max(longest, v); }
                                    share += 100.0 * n / st.length / yaws; mean += (double) all / Math.max(1, n) / yaws;
                                }
                                if (r == 2 && way == 1) {
                                    int[] far = g.read(depth, W * H);
                                    int beyond = 0;
                                    for (int v : far) if (Float.intBitsToFloat(v) > 16384) beyond++;
                                    System.out.printf("      %s: %.2f%% of the picture beyond 16384 blocks; sun rays to all %.3f ms, to a quarter of the distance %.3f ms%n", names[e], 100.0 * beyond / far.length, ms, g.time(cut, params.address(), W, H, runs));
                                }
                                if (r == 2 && y == 0 && way > 0 && a.containsKey("out")) save(g.read(image, W * H), Path.of(a.get("out"), view + "_" + half + "_" + names[e] + (way == 1 ? "_columns" : "_triangles") + ".png"));
                            }
                        }
                        if (both) {
                            int bad = 0;
                            for (int i = 0; i < W * H; i++) { float u = Float.intBitsToFloat(seen[0][i]), v = Float.intBitsToFloat(seen[1][i]); if (Math.abs(u - v) > 0.01 + Math.abs(v) * 1e-4) bad++; }
                            wrong += 100.0 * bad / (W * H) / yaws;
                        }
                    }
                    System.out.printf("   %-8s far part %3.0f%%, %3.0f steps (most %4d), all three rays %3.0f | columns %s | with curve %s%s%n", names[e], share, mean, longest, bounce, row(sum[0], worst[0]), row(sum[1], worst[1]),
                            both ? " | triangles " + row(sum[2], worst[2]) + String.format(" | differ %.3f%%", wrong) : "");
                }
                c.free(g);
                if (t != null) t.free(g);
            }
        }
    }

    static String row(double[] m, double[] w) { return String.format("%.2f %.2f %.2f ms (worst %.2f %.2f %.2f)", m[1], m[2], m[3], w[1], w[2], w[3]); }

    static void put(Gpu.Buf p, Scene s, Columns c, Triangles t, Gpu.Buf image, Gpu.Buf depth, Gpu.Buf near, Gpu.Buf stats, float eye, double yaw, double pitch, float curve, float box) {
        ByteBuffer b = MemoryUtil.memByteBuffer(p.mapped(), 1024).order(ByteOrder.nativeOrder());
        b.putLong(t == null ? 0 : t.tlas);
        for (var x : new Gpu.Buf[]{c.slots, c.tops, c.heights, c.columns, c.runBase, c.runs}) b.putLong(x.address());
        b.putLong(t == null ? 0 : t.quadBase.address()).putLong(t == null ? 0 : t.quads.address());
        for (var x : new Gpu.Buf[]{c.colours, image, depth, near, stats}) b.putLong(x.address());
        double cp = Math.cos(pitch), sp = Math.sin(pitch), cy = Math.cos(yaw), sy = Math.sin(yaw), tall = Math.tan(Math.toRadians(35)), wide = tall * W / H;
        vec(b, 0.5, eye, 0.5);
        vec(b, cy * wide, 0, sy * wide);
        vec(b, sy * sp * tall, cp * tall, -cy * sp * tall);
        vec(b, sy * cp, sp, -cy * cp);
        double up = Double.parseDouble(System.getProperty("sun", "0.5")), l = Math.sqrt(0.6 * 0.6 + up * up + 0.35 * 0.35);
        vec(b, 0.6 / l, up / l, 0.35 / l);
        b.putInt(W).putInt(H).putInt(s.levels).putInt(2 * s.half).putInt(128 * s.half).putFloat(curve).putFloat(box).putFloat(c.highest);
        for (int i = 0; i < 10; i++) if (i < s.levels) { int st = 1 << i; vec4(b, s.px - s.origin[i][0] * st, s.pz - s.origin[i][1] * st, st, 1f / st); } else vec(b, 0, 0, 0);
        for (int i = 0; i < 10; i++) {
            if (i < s.levels) b.putInt(s.origin[i][0]).putInt(s.origin[i][1]); else b.putLong(0);
            if (i > 0 && i < s.levels) b.putInt(s.origin[i - 1][0] / 2 - s.origin[i][0]).putInt(s.origin[i - 1][1] / 2 - s.origin[i][1]); else b.putLong(0);
        }
    }

    static void vec(ByteBuffer b, double x, double y, double z) { vec4(b, (float) x, (float) y, (float) z, 0); }
    static void vec4(ByteBuffer b, float x, float y, float z, float w) { b.putFloat(x).putFloat(y).putFloat(z).putFloat(w); }

    static void save(int[] rgb, Path to) throws Exception {
        Files.createDirectories(to.getParent());
        BufferedImage i = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        i.setRGB(0, 0, W, H, rgb, 0, W);
        ImageIO.write(i, "png", to.toFile());
    }
}
