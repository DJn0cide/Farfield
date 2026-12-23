package com.farfield.spike;

import com.farfield.core.FarTile;
import com.farfield.core.FarView;
import com.farfield.core.TileCodec;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.IntStream;

/** A captured view with colours instead of blocks, ready for either way of drawing. */
final class Scene {
    static final int DEEP = 512, NONE = Integer.MIN_VALUE;   // the world's floor
    /** One tile: runs from the top down, air as runs of colour 0, neighbours' hidden layers left out. */
    static final class Tile {
        int level, x, z, slot, count;     // slot: place in its square
        int[] start = new int[4097];      // row order
        int[] run = new int[0];           // top + 512 | colour << 12
        int[] quads;                      // 13 numbers a quad: 4 corners, colour | side << 24
    }

    int px, pz, half, levels;
    Tile[] tiles;
    int[][] origin;                       // of each square, in columns of its level
    int[] colours;
    private final Map<Long, Integer> colourOf = new HashMap<>();
    private final Map<Long, Tile> byPlace = new HashMap<>();

    static Scene load(Path file, int half) throws Exception {
        Scene s = new Scene();
        FarTile[] raw;
        Map<Integer, int[]> looks = new HashMap<>();
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file), 1 << 20))) {
            if (in.readInt() != 0xFA4F1E1D) throw new IllegalArgumentException("not a view: " + file);
            s.px = in.readInt(); s.pz = in.readInt(); s.half = in.readInt(); s.levels = in.readInt();
            byte[][] b = new byte[in.readInt()][];
            for (int i = 0; i < b.length; i++) b[i] = in.readNBytes(in.readInt());
            raw = Arrays.stream(b).parallel().map(TileCodec::decode).toArray(FarTile[]::new);
            for (int n = in.readInt(); n > 0; n--) looks.put(in.readInt(), new int[]{in.readInt(), in.readByte(), in.readByte()});
        }
        s.colourOf.put(-1L, 0);
        Tile[] t = new Tile[raw.length];
        for (int i = 0; i < t.length; i++) t[i] = s.convert(raw[i], looks);
        if (half * 2 == s.half) t = s.halve(t);
        else if (half != s.half) throw new IllegalArgumentException("half " + half);
        s.tiles = t;
        FarView v = new FarView(s.half, s.levels);
        s.origin = new int[s.levels][];
        for (int l = 0; l < s.levels; l++) s.origin[l] = new int[]{v.first(l, s.px) * 64, v.first(l, s.pz) * 64};
        for (Tile q : t) {
            q.slot = (q.z - s.origin[q.level][1] / 64) * 2 * s.half + q.x - s.origin[q.level][0] / 64;
            s.byPlace.put(place(q.level, q.x, q.z), q);
        }
        s.colours = new int[s.colourOf.size()];
        for (var e : s.colourOf.entrySet()) if (e.getValue() != 0) s.colours[e.getValue()] = (int) (long) e.getKey();
        return s;
    }

    private static long place(int l, int x, int z) { return (long) l << 56 | (x & 0xFFFFFFFL) << 28 | z & 0xFFFFFFFL; }

    private Tile convert(FarTile f, Map<Integer, int[]> looks) {
        Tile t = new Tile();
        t.level = f.level; t.x = f.x; t.z = f.z;
        int[] out = new int[f.runs() * 2 + 1];
        int n = 0;
        for (int c = 0; c < 4096; c++) {
            t.start[c] = n;
            int above = NONE;
            for (int i = f.start[c + 1] - 1; i >= f.start[c]; i--) {
                int[] look = looks.get(f.palette[f.block[i] & 0xFFFF]);
                int rgb = look[0];
                if (look[1] > 0 && f.tints.length > 0) rgb = f.tints[f.tint[c] & 0xFFFF][look[1] - 1];
                Integer col = colourOf.get((long) rgb);
                if (col == null) colourOf.put((long) rgb, col = colourOf.size());
                if (above != NONE && above != f.top[i]) out[n++] = above + DEEP;       // air between
                int w = f.top[i] + DEEP | col << 12;
                if (n > t.start[c] && out[n - 1] >>> 12 == col) { above = f.bottom[i]; continue; }
                out[n++] = w;
                above = f.bottom[i];
            }
            if (above != NONE && above > -DEEP) out[n++] = above + DEEP;
        }
        t.start[4096] = n;
        t.run = Arrays.copyOf(out, n);
        return t;
    }

    /** The same land with every level starting at half the distance: four tiles become one of the next level, one column of each four kept. */
    private Tile[] halve(Tile[] all) {
        Map<Long, Tile> out = new HashMap<>();
        FarView v = new FarView(half / 2, levels + 1);
        Map<Long, Tile> old = new HashMap<>();
        for (Tile t : all) old.put(place(t.level, t.x, t.z), t);
        var places = v.tiles(px, pz);
        for (var p : places) {
            Tile t = old.get(place(p.level(), p.x(), p.z()));
            if (t == null) {
                t = new Tile();
                t.level = p.level(); t.x = p.x(); t.z = p.z();
                int[] run = new int[65536 * 2];
                int n = 0;
                for (int c = 0; c < 4096; c++) {
                    t.start[c] = n;
                    int cx = (c & 63) * 2, cz = (c >> 6) * 2;
                    Tile s = old.get(place(t.level - 1, t.x * 2 + (cx >> 6), t.z * 2 + (cz >> 6)));
                    if (s == null) continue;          // the outer rim, where the captured view ends
                    int k = (cz & 63) * 64 + (cx & 63);
                    for (int i = s.start[k]; i < s.start[k + 1]; i++) run[n++] = s.run[i];
                }
                t.start[4096] = n;
                t.run = Arrays.copyOf(run, n);
            }
            out.put(place(t.level, t.x, t.z), t);
        }
        half /= 2; levels++;
        return out.values().toArray(Tile[]::new);
    }

    /** Leaves out layers no one can see: below the lowest neighbour's lowest open spot. Columns at a tile's edge keep all. */
    long trim() {
        IntStream.range(0, tiles.length).parallel().forEach(i -> {
            Tile t = tiles[i];
            int[] low = new int[4096], start = new int[4097], run = new int[t.run.length];
            for (int c = 0; c < 4096; c++) {          // top of the ground that is solid all the way down
                int y = 0;
                for (int k = t.start[c + 1] - 1; k >= t.start[c] && t.run[k] >>> 12 != 0; k--) y = t.run[k] & 4095;
                low[c] = y;
            }
            int n = 0;
            for (int c = 0; c < 4096; c++) {
                start[c] = n;
                int x = c & 63, z = c >> 6, seen = 0;
                if (x > 0 && x < 63 && z > 0 && z < 63) seen = Math.min(Math.min(low[c - 1], low[c + 1]), Math.min(low[c - 64], low[c + 64]));
                for (int k = t.start[c]; k < t.start[c + 1]; k++) {
                    run[n++] = t.run[k];
                    if ((t.run[k] & 4095) <= low[c] && (k + 1 >= t.start[c + 1] || (t.run[k + 1] & 4095) <= seen)) break;
                }
            }
            start[4096] = n;
            t.start = start; t.run = Arrays.copyOf(run, n);
        });
        return Arrays.stream(tiles).mapToLong(t -> t.run.length).sum();
    }

    int highest(int blockX, int blockZ) {
        for (Tile t : tiles) if (t.level == 0 && Math.floorDiv(blockX, 64) == t.x && Math.floorDiv(blockZ, 64) == t.z) {
            int c = Math.floorMod(blockZ, 64) * 64 + Math.floorMod(blockX, 64);
            return t.start[c] == t.start[c + 1] ? -DEEP : (t.run[t.start[c]] & 4095) - DEEP;
        }
        return 0;
    }

    // ---- faces

    long mesh() {
        IntStream.range(0, tiles.length).parallel().forEach(i -> new Mesher().tile(tiles[i]));
        return Arrays.stream(tiles).mapToLong(t -> t.count).sum();
    }

    private final class Mesher {
        int[] q = new int[13 * 20000];
        int n, step;

        void quad(int colour, int side, int... v) {
            if (n + 13 > q.length) q = Arrays.copyOf(q, q.length * 2);
            System.arraycopy(v, 0, q, n, 12);
            q[n + 12] = colour | side << 24;
            n += 13;
        }

        void tile(Tile t) {
            step = 1 << t.level;
            flat(t, false);
            flat(t, true);
            for (int side = 2; side < 6; side++) walls(t, side);
            t.quads = Arrays.copyOf(q, n);
            t.count = n / 13;
        }

        /** Upper or lower faces: merged where height and colour are the same. */
        void flat(Tile t, boolean under) {
            Map<Integer, java.util.BitSet> layers = new HashMap<>();
            for (int c = 0; c < 4096; c++) for (int k = t.start[c]; k < t.start[c + 1]; k++) {
                int r = t.run[k];
                if (r >>> 12 == 0) continue;
                if (!under) { if (k > t.start[c] && t.run[k - 1] >>> 12 != 0) continue; }
                else { if (k + 1 >= t.start[c + 1] || t.run[k + 1] >>> 12 != 0) continue; r = r & ~4095 | t.run[k + 1] & 4095; }
                layers.computeIfAbsent(r, x -> new java.util.BitSet(4096)).set(c);
            }
            for (var e : layers.entrySet()) {
                var b = e.getValue();
                int y = (e.getKey() & 4095) - DEEP, col = e.getKey() >>> 12;
                for (int c = b.nextSetBit(0); c >= 0; c = b.nextSetBit(c)) {
                    int x = c & 63, z = c >> 6, w = 1, h = 1;
                    while (x + w < 64 && b.get(c + w)) w++;
                    grow: while (z + h < 64) { for (int i = 0; i < w; i++) if (!b.get(c + h * 64 + i)) break grow; h++; }
                    for (int j = 0; j < h; j++) b.clear(c + j * 64, c + j * 64 + w);
                    int x0 = x * step, z0 = z * step, x1 = x0 + w * step, z1 = z0 + h * step;
                    quad(col, under ? 1 : 0, x0, y, z0, x1, y, z0, x1, y, z1, x0, y, z1);
                }
            }
        }

        void walls(Tile t, int side) {
            int dx = side == 2 ? -1 : side == 3 ? 1 : 0, dz = side == 4 ? -1 : side == 5 ? 1 : 0;
            Tile next = byPlace.get(place(t.level, t.x + dx, t.z + dz));
            for (int line = 0; line < 64; line++) {
                Map<Long, Integer> open = new HashMap<>();       // span and colour: where along the line it began
                for (int a = 0; a <= 64; a++) {
                    Map<Long, Integer> now = new HashMap<>();
                    if (a < 64) {
                        int x = dx != 0 ? line : a, z = dx != 0 ? a : line, nx = x + dx, nz = z + dz;
                        Tile o = nx < 0 || nx > 63 || nz < 0 || nz > 63 ? next : t;
                        int c = z * 64 + x, m = (nz & 63) * 64 + (nx & 63);
                        for (int k = t.start[c]; k < t.start[c + 1]; k++) {
                            int col = t.run[k] >>> 12, top = t.run[k] & 4095, low = k + 1 < t.start[c + 1] ? t.run[k + 1] & 4095 : 0;
                            if (col == 0) continue;
                            if (o == null || o.start[m] == o.start[m + 1]) { now.put((long) col << 24 | top << 12 | low, a); continue; }
                            int first = o.run[o.start[m]] & 4095;
                            if (top > first) { now.put((long) col << 24 | top << 12 | Math.max(low, first), a); }
                            for (int j = o.start[m]; j < o.start[m + 1]; j++) if (o.run[j] >>> 12 == 0) {
                                int hi = Math.min(top, o.run[j] & 4095), lo = Math.max(low, j + 1 < o.start[m + 1] ? o.run[j + 1] & 4095 : 0);
                                if (hi > lo) now.put((long) col << 24 | hi << 12 | lo, a);
                            }
                        }
                    }
                    for (var e : open.entrySet()) {
                        if (now.containsKey(e.getKey())) { now.put(e.getKey(), e.getValue()); continue; }
                        long key = e.getKey();
                        int y1 = (int) (key >> 12 & 4095) - DEEP, y0 = (int) (key & 4095) - DEEP, a0 = e.getValue() * step, a1 = a * step, f = (line + (side == 3 || side == 5 ? 1 : 0)) * step;
                        if (dx != 0) quad((int) (key >> 24), side, f, y0, a0, f, y0, a1, f, y1, a1, f, y1, a0);
                        else quad((int) (key >> 24), side, a0, y0, f, a1, y0, f, a1, y1, f, a0, y1, f);
                    }
                    open = now;
                }
            }
        }
    }
}
