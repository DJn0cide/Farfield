package com.farfield.mod;

import com.farfield.core.FarTile;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** Debug tool (-Dfarfield.noise="x,z;x,z"): tiles of every world that is not Geoforge's against the chunks the game generates in the same place, and what tiles cost. */
final class NoiseCheck {
    private NoiseCheck() {}

    static void run(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) try {
            Land land = Farfield.land(level);
            if (!(land instanceof NoiseLand)) continue;
            String name = level.dimension().location().toString();
            Land.Maker maker = land.maker();
            for (String site : System.getProperty("farfield.noise").split(";")) {
                String[] a = site.split("[,:]");
                int tx = Math.floorDiv(Integer.parseInt(a[0].trim()), 64), tz = Math.floorDiv(Integer.parseInt(a[1].trim()), 64);
                FarTile t = maker.make(0, tx, tz, true);
                int[] off = new int[8];
                int same = 0, all = 0, solid = 0, both = 0, either = 0, worst = 0;
                String where = "";
                var pos = new BlockPos.MutableBlockPos();
                for (int k = 0; k < FarTile.COLUMNS; k++) {
                    int x = tx * 64 + (k & 63), z = tz * 64 + (k >> 6);
                    LevelChunk c = level.getChunk(x >> 4, z >> 4);
                    int[] n = HeightLook.near(c, x & 15, z & 15), f = HeightLook.far(t, k);
                    int d = Math.abs(n[0] - f[0]);
                    if (n[0] != HeightLook.NONE || f[0] != HeightLook.NONE) off[Math.min(d < 0 ? 7 : d, 7)]++;
                    if (d > worst && n[0] != HeightLook.NONE && f[0] != HeightLook.NONE) { worst = d; where = x + " " + z + ": chunk " + n[0] + ", far " + f[0] + HeightLook.runs(t, k); }
                    if (d == 0 && n[0] != HeightLook.NONE) { all++; if (n[2] == f[2]) same++; }
                    int r = t.start[k];
                    for (int y = level.getMinBuildHeight(); y < Math.min(level.getMaxBuildHeight(), 128); y++) {
                        while (r < t.start[k + 1] && t.top[r] <= y) r++;
                        boolean far = r < t.start[k + 1] && t.bottom[r] <= y, near = !c.getBlockState(pos.set(x, y, z)).isAir();
                        if (far && near) both++;
                        if (far || near) either++;
                    }
                }
                Farfield.LOG.info(String.format("NOISE %s %s: ground off by 0/1/2/3/4/5/6/7+ blocks: %s; the same block on top in %d of %d; %.1f %% of what is filled in one is filled in both; worst %d at %s",
                        name, site, java.util.Arrays.toString(off), same, all, 100.0 * both / Math.max(either, 1), worst, where));
            }
            StringBuilder cost = new StringBuilder();
            for (int l = 0; l < 10; l++) {
                double[] ms = new double[2];
                int runs = 0;
                for (int i = 0; i < 9; i++) {
                    int x = 3 + i * 7, z = -5 - i * 3;
                    long t0 = System.nanoTime();
                    maker.makeRough(l, x, z);
                    long t1 = System.nanoTime();
                    runs = maker.make(l, x, z, true).runs();
                    if (i > 0) { ms[0] += (t1 - t0) * 1.25e-7; ms[1] += (System.nanoTime() - t1) * 1.25e-7; }
                }
                cost.append(String.format("  level %d: %.1f / %.1f ms, %d runs", l, ms[0], ms[1], runs));
            }
            Farfield.LOG.info("NOISE {} a rough and a full tile:{}", name, cost);
        } catch (Throwable e) { Farfield.LOG.error("NOISE check failed", e); }
    }

    /** As HeightCheck looks at a column, without Geoforge. */
    private static final class HeightLook {
        static final int NONE = Integer.MIN_VALUE;

        static boolean ground(BlockState s) {
            return !s.isAir() && s.getFluidState().isEmpty() && s.blocksMotion() && !s.is(net.minecraft.tags.BlockTags.LEAVES) && !s.is(net.minecraft.tags.BlockTags.LOGS) && !s.is(net.minecraft.world.level.block.Blocks.ICE);
        }
        static int[] near(LevelChunk c, int x, int z) {
            var p = new BlockPos.MutableBlockPos();
            for (int y = c.getMaxBuildHeight() - 1; y >= c.getMinBuildHeight(); y--) {
                BlockState s = c.getBlockState(p.set(c.getPos().getMinBlockX() + x, y, c.getPos().getMinBlockZ() + z));
                if (ground(s)) return new int[]{y + 1, 0, Block.getId(s.getBlock().defaultBlockState())};
            }
            return new int[]{NONE, 0, 0};
        }
        static int[] far(FarTile t, int k) {
            for (int i = t.start[k + 1] - 1; i >= t.start[k]; i--) {
                BlockState s = Block.stateById(t.palette[t.block[i] & 0xFFFF]);
                if (ground(s)) return new int[]{t.top[i], 0, Block.getId(s.getBlock().defaultBlockState())};
            }
            return new int[]{NONE, 0, 0};
        }
        static String runs(FarTile t, int k) {
            StringBuilder b = new StringBuilder();
            for (int i = t.start[k]; i < t.start[k + 1]; i++) b.append(' ').append(t.bottom[i]).append("..").append(t.top[i]).append(' ').append(Block.stateById(t.palette[t.block[i] & 0xFFFF]).getBlock().getDescriptionId());
            return b.toString();
        }
    }
}
