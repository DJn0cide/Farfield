package com.farfield.mod;

import com.farfield.core.FarTile;
import com.geoforge.mod.world.GeoChunkGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** Debug tool (-Dfarfield.check="x,z;x,z"): full tiles against the chunks the game generates in the same place, ground and water. */
final class HeightCheck {
    private static final int NONE = Integer.MIN_VALUE;

    private HeightCheck() {}

    static void run(MinecraftServer server) {
        try {
            var level = server.overworld();
            var gen = (GeoChunkGenerator) level.getChunkSource().getGenerator();
            for (String site : System.getProperty("farfield.check").split(";")) {
                String[] at = site.split(",");
                int tx = Math.floorDiv(Integer.parseInt(at[0]), 64), tz = Math.floorDiv(Integer.parseInt(at[1]), 64);
                FarTile t = new TileMaker(gen, false).make(0, tx, tz, true), rough = new TileMaker(gen, false).makeRough(0, tx, tz);
                int[] off = new int[8];
                int worst = 0, wet = 0, dryFar = 0, dryNear = 0, level_ = 0, farOff = 0;
                String where = "", sample = "";
                for (int cz = 0; cz < 4; cz++) for (int cx = 0; cx < 4; cx++) {
                    LevelChunk c = level.getChunk(tx * 4 + cx, tz * 4 + cz);
                    for (int i = 0; i < 256; i++) {
                        int x = cx * 16 + (i & 15), z = cz * 16 + (i >> 4), k = z * 64 + x;
                        int[] near = near(c, i & 15, i >> 4), far = far(t, k), r = far(rough, k);
                        int d = Math.abs(near[0] - far[0]);
                        off[Math.min(d, 7)]++;
                        farOff += Math.abs(near[0] - r[0]);
                        if (d > worst) { worst = d; where = (tx * 64 + x) + " " + (tz * 64 + z) + ": chunk " + near[0] + ", far " + far[0]; }
                        if (near[1] != NONE && far[1] != NONE) { wet++; if (near[1] != far[1]) level_++; }
                        else if (near[1] != NONE) { dryFar++; sample = (tx * 64 + x) + " " + (tz * 64 + z) + ": ground " + near[0] + "/" + far[0] + ", water in the chunk up to " + near[1] + ", far column" + runs(t, k); }
                        else if (far[1] != NONE) dryNear++;
                    }
                }
                Farfield.LOG.info(String.format("CHECK %s: ground off by 0/1/2/3/4/5/6/7+ blocks: %s; worst %d at %s; rough tile off by %.1f on average; water in both %d (level differs %d), only in the chunk %d, only far %d %s",
                        site, java.util.Arrays.toString(off), worst, where, farOff / 4096.0, wet, level_, dryFar, dryNear, sample));
            }
        } catch (Exception e) { Farfield.LOG.error("CHECK failed", e); }
        server.halt(false);
    }

    private static boolean ground(BlockState s) {
        return !s.isAir() && s.getFluidState().isEmpty() && s.blocksMotion() && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS) && !s.is(Blocks.ICE);
    }

    private static String runs(FarTile t, int k) {
        StringBuilder b = new StringBuilder();
        for (int i = t.start[k]; i < t.start[k + 1]; i++) b.append(' ').append(t.bottom[i]).append("..").append(t.top[i]).append(' ').append(Block.stateById(t.palette[t.block[i] & 0xFFFF]).getBlock());
        return b.toString();
    }

    /** Top of the ground, and of the water over it. */
    private static int[] near(LevelChunk c, int x, int z) {
        int water = NONE;
        var p = new BlockPos.MutableBlockPos();
        for (int y = c.getMaxBuildHeight() - 1; y >= c.getMinBuildHeight(); y--) {
            BlockState s = c.getBlockState(p.set(c.getPos().getMinBlockX() + x, y, c.getPos().getMinBlockZ() + z));
            if (water == NONE && (s.is(Blocks.WATER) || s.is(Blocks.ICE))) water = y + 1;
            if (ground(s)) return new int[]{y + 1, water};
        }
        return new int[]{c.getMinBuildHeight(), water};
    }

    private static int[] far(FarTile t, int k) {
        int water = NONE;
        for (int i = t.start[k + 1] - 1; i >= t.start[k]; i--) {
            BlockState s = Block.stateById(t.palette[t.block[i] & 0xFFFF]);
            if (water == NONE && (s.is(Blocks.WATER) || s.is(Blocks.ICE))) water = t.top[i];
            if (ground(s)) return new int[]{t.top[i], water};
        }
        return new int[]{NONE, water};
    }
}
