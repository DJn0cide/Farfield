package com.farfield.mod;

import com.geoforge.mod.compat.dh.LodCaverns;
import com.geoforge.mod.compat.dh.LodColumns;
import com.geoforge.mod.world.GeoChunkGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.Map;
import java.util.TreeMap;

/** Debug tool (-Dfarfield.caves="x,z;x,z"): the caves far land shows against real chunks, their time, and what covers the rock in each cave biome. */
final class CaveCheck {
    private CaveCheck() {}

    private static final int N = 64, LOW = GeoChunkGenerator.MIN_Y, HIGH = LOW + GeoChunkGenerator.HEIGHT;

    /** Share of floors and roofs with each block, what gives light under a roof. */
    private static final class Cover {
        final Map<String, Integer> floor = new TreeMap<>(), roof = new TreeMap<>(), hangs = new TreeMap<>();
        int floors, roofs, lamps, lampColumns;
    }

    static void run(MinecraftServer server) {
        try {
            var level = server.overworld();
            var gen = (GeoChunkGenerator) level.getChunkSource().getGenerator();
            Map<String, Cover> covers = new TreeMap<>();
            for (String site : System.getProperty("farfield.caves").split(";")) {
                String[] at = site.split(",");
                int x0 = Math.floorDiv(Integer.parseInt(at[0]), N) * N, z0 = Math.floorDiv(Integer.parseInt(at[1]), N) * N;
                var caves = new LodCaverns();
                boolean[][] open = new boolean[N * N][HIGH - LOW];
                fill(caves, gen, x0, z0, 1, open);
                long both = 0, only = 0, lost = 0, big = 0, bigLost = 0;
                for (int cz = 0; cz < 4; cz++) for (int cx = 0; cx < 4; cx++) {
                    LevelChunk chunk = level.getChunk((x0 >> 4) + cx, (z0 >> 4) + cz);
                    var p = new BlockPos.MutableBlockPos();
                    for (int k = 0; k < 256; k++) {
                        int x = chunk.getPos().getMinBlockX() + (k & 15), z = chunk.getPos().getMinBlockZ() + (k >> 4), run = 0;
                        boolean[] o = open[(z - z0) * N + x - x0];
                        int top = chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, k & 15, k >> 4) - 40;
                        for (int y = LOW; y < top; y++) {
                            BlockState s = chunk.getBlockState(p.set(x, y, z));
                            boolean real = !s.blocksMotion() && s.getFluidState().isEmpty();
                            if (real && o[y - LOW]) both++; else if (real) lost++; else if (o[y - LOW]) only++;
                            if (real) { run++; continue; }
                            if (run >= 12) { big += run; for (int j = 1; j <= run; j++) if (!o[y - j - LOW]) bigLost++; }
                            if (run >= 6) cover(level, covers, chunk, p, x, y - run, y, z);
                            run = 0;
                        }
                    }
                }
                int[][] tallest = new int[2][4];               // a place to look from: the highest gap, and the highest one that reaches down to the lava
                for (int c = 0; c < N * N; c++) for (int y = 0, run = 0; y < HIGH - LOW; y++) {
                    if (open[c][y]) { run++; continue; }
                    for (int i = 0; i < 2; i++) if (run > tallest[i][3] && (i == 0 || y - run + LOW < -400)) tallest[i] = new int[]{x0 + (c & 63), y - run / 2 + LOW, z0 + (c >> 6), run};
                    run = 0;
                }
                Farfield.LOG.info("CAVES " + site + ": highest gap (x, middle, z, height) " + java.util.Arrays.toString(tallest[0]) + ", deep down " + java.util.Arrays.toString(tallest[1]));
                StringBuilder wider = new StringBuilder();       // columns of 2, 4, 8 blocks against those of 1 block in their middle
                boolean[][] wide = new boolean[N * N][HIGH - LOW];
                for (int step = 2; step <= 8; step *= 2) {
                    fill(caves, gen, x0, z0, step, wide);
                    long high = 0, closed = 0, same = 0, opened = 0;
                    for (int z = 0; z < N / step; z++) for (int x = 0; x < N / step; x++) {
                        boolean[] a = open[(z * step + step / 2) * N + x * step + step / 2], b = wide[z * N + x];
                        for (int y = 0, run = 0; y < HIGH - LOW; y++) {
                            if (a[y]) { run++; if (b[y]) same++; continue; }
                            if (b[y]) opened++;
                            if (run >= 12) { high += run; for (int j = 1; j <= run; j++) if (!b[y - j]) closed++; }
                            run = 0;
                        }
                    }
                    wider.append(String.format(" [%d: %.1f%% of high gaps closed, %.1f%% too much]", step, 100.0 * closed / high, 100.0 * opened / same));
                }
                for (int l = 0; l < 3; l++) wider.append(String.format(" level %d: %.1f runs a column", l, new TileMaker(gen, false).makeCaves(l, x0 / N >> l, z0 / N >> l).runs() / 4096.0));
                StringBuilder times = new StringBuilder();
                for (int step = 1; step <= 8; step *= 2) {
                    long t0 = System.nanoTime();
                    for (int i = 0; i < 24; i++) fill(caves, gen, x0 + i * N * step, z0, step, null);
                    times.append(String.format(" %.1f", (System.nanoTime() - t0) * 1e-6 / 24));
                }
                Farfield.LOG.info(String.format("CAVES %s: open in both %d, only far %d, only real %d; in gaps from 12 high %d, of them closed far off %d; ms a tile at 1, 2, 4, 8 blocks%s", site, both, only, lost, big, bigLost, times) + wider);
            }
            covers.forEach((biome, c) -> Farfield.LOG.info("CAVES " + biome + ": floor of " + c.floors + shares(c.floor, c.floors) + " | roof of " + c.roofs + shares(c.roof, c.roofs)
                    + " | lights under " + c.lampColumns + " roofs, " + c.lamps + " in all" + shares(c.hangs, c.roofs)));
        } catch (Exception e) { Farfield.LOG.error("CAVES failed", e); }
        server.halt(false);
    }

    private static void fill(LodCaverns caves, GeoChunkGenerator gen, int x0, int z0, int step, boolean[][] open) {
        if (open != null) for (boolean[] o : open) java.util.Arrays.fill(o, true);
        caves.fill(gen, x0, z0, step, N, new LodColumns.Sink() {
            @Override public void segment(int c, int from, int to, BlockState s) { if (open != null && (s.blocksMotion() || !s.getFluidState().isEmpty())) java.util.Arrays.fill(open[c], from - LOW, to - LOW, false); }
            @Override public void tints(int c, int grass, int foliage, int water) {}
        });
    }

    private static void cover(net.minecraft.server.level.ServerLevel level, Map<String, Cover> all, LevelChunk chunk, BlockPos.MutableBlockPos p, int x, int from, int to, int z) {
        Cover c = all.computeIfAbsent(level.getBiome(p.set(x, from, z)).unwrapKey().map(k -> k.location().toString()).orElse("?"), k -> new Cover());
        if (from > LOW) { c.floor.merge(name(chunk.getBlockState(p.set(x, from - 1, z))), 1, Integer::sum); c.floors++; }
        c.roof.merge(name(chunk.getBlockState(p.set(x, to, z))), 1, Integer::sum); c.roofs++;
        int lamps = 0;
        for (int y = from; y < to; y++) {
            BlockState s = chunk.getBlockState(p.set(x, y, z));
            if (s.getLightEmission() == 0) continue;
            c.hangs.merge(name(s) + (y > (from + to) / 2 ? " high" : " low"), 1, Integer::sum);
            lamps++;
        }
        c.lamps += lamps;
        if (lamps > 0) c.lampColumns++;
        p.set(x, to, z);
    }

    private static String name(BlockState s) { return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString().replace("minecraft:", ""); }

    private static String shares(Map<String, Integer> m, int of) {
        StringBuilder b = new StringBuilder();
        m.entrySet().stream().sorted((a, d) -> d.getValue() - a.getValue()).limit(9).filter(e -> e.getValue() * 50 > of).forEach(e -> b.append(String.format(" %s %.0f%%", e.getKey(), 100.0 * e.getValue() / of)));
        return b.toString();
    }
}
