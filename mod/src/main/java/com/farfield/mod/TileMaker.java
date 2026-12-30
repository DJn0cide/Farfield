package com.farfield.mod;

import com.farfield.core.FarTile;
import com.geoforge.mod.compat.dh.LodCaverns;
import com.geoforge.mod.compat.dh.LodColumns;
import com.geoforge.mod.world.GeoChunkGenerator;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Makes tiles from Geoforge's own answer to "what is at this column", without any chunk. One per thread. */
final class TileMaker implements Land.Maker {
    private final GeoChunkGenerator gen;
    private final LodColumns source = new LodColumns();
    private final LodCaverns caves = new LodCaverns();
    private final FarTile.Builder b = new FarTile.Builder();
    /** Rough land: the narrowest column looked at. From 8 blocks on Geoforge leaves its erosion patches out, a good part of the time. */
    private static final int ROUGH = 8;
    private int wide = 1, across = FarTile.N;     // columns one sample fills, samples along a side
    private final int[][] runs = new int[FarTile.N][3 * 64], colours = new int[FarTile.N][3];
    private final int[] used = new int[FarTile.N];
    private int row;
    /** A sample of a rough tile fills wide x wide columns: a row of samples is kept, then written that many times. */
    private final LodColumns.Sink rough = new LodColumns.Sink() {
        @Override public void segment(int c, int from, int to, BlockState s) {
            turn(c);
            int i = c % across, n = used[i];
            if (n > 0) from = Math.max(from, runs[i][n * 3 - 2]);
            if (to <= from || n == 64) return;
            runs[i][n * 3] = from; runs[i][n * 3 + 1] = to; runs[i][n * 3 + 2] = id(s);
            used[i] = n + 1;
        }
        @Override public void tints(int c, int grass, int foliage, int water) { turn(c); int[] t = colours[c % across]; t[0] = grass; t[1] = foliage; t[2] = water; }
    };
    /** The game's table of all blocks is far larger than the processor's cache: the few blocks of a tile are remembered here. */
    private final BlockState[] seen = new BlockState[256];
    private final int[] numbers = new int[256];
    private int id(BlockState s) {
        int h = s.hashCode(), i = (h ^ h >>> 8 ^ h >>> 16) & 255;
        if (seen[i] == s) return numbers[i];
        seen[i] = s;
        return numbers[i] = Block.getId(s);
    }

    private void turn(int c) { if (c / across != row) writeRow(); }
    private void writeRow() {
        for (int j = 0; j < wide; j++) for (int x = 0; x < FarTile.N; x++) {
            int c = (row * wide + j) * FarTile.N + x, i = x / wide;
            b.tints(c, colours[i][0], colours[i][1], colours[i][2]);
            for (int k = 0; k < used[i]; k++) b.run(c, runs[i][k * 3], runs[i][k * 3 + 1], runs[i][k * 3 + 2]);
        }
        java.util.Arrays.fill(used, 0);
        row++;
    }

    private final LodColumns.Sink sink = new LodColumns.Sink() {
        int column, end;
        @Override public void segment(int c, int from, int to, BlockState s) {
            if (c != column) { column = c; end = Integer.MIN_VALUE; }
            from = Math.max(from, end);        // Geoforge lets a building or tree start inside the ground
            if (to <= from) return;
            b.run(c, from, to, id(s));
            end = to;
        }
        @Override public void tints(int c, int grass, int foliage, int water) { if (c == 0) column = -1; b.tints(c, grass, foliage, water); }
    };

    private final boolean structures;

    TileMaker(GeoChunkGenerator gen, boolean structures) { this.gen = gen; this.structures = structures; }

    /** After make: are the structures in it, too? */
    @Override public boolean complete() { return source.complete; }

    /** @param wait for structures nobody has built yet; else the tile comes without any of them ({@link #complete}) */
    @Override public FarTile make(int level, int x, int z, boolean wait) {
        int size = FarTile.N << level;
        source.structures = structures; source.onlyReady = !wait;
        b.begin();
        source.fill(gen, x * size, z * size, 1 << level, FarTile.N, sink);
        return b.build(level, x, z);
    }

    /** The same tile from a quarter of the samples or fewer, for a first look at a whole view. */
    @Override public FarTile makeRough(int level, int x, int z) {
        int size = FarTile.N << level, step = Math.max(ROUGH, 2 << level);
        source.structures = false;
        across = size / step; wide = FarTile.N / across; row = 0;
        b.begin();
        source.fill(gen, x * size, z * size, step, across, rough);
        writeRow();
        return b.build(level, x, z);
    }

    /** The deep caves under the tile (level: that of the land above, narrow columns only). */
    @Override public FarTile makeCaves(int level, int x, int z) {
        int size = FarTile.N << level;
        b.begin();
        b.tints(0, 0xFFFFFF, 0xFFFFFF, 0xFFFFFF);
        caves.fill(gen, x * size, z * size, 1 << level, FarTile.N, sink);
        return b.build(FarTile.CAVES + level, x, z);
    }

    @Override public Boolean structures(int level, int x, int z, java.util.function.BooleanSupplier stop) {
        int size = FarTile.N << level;
        var feet = com.geoforge.mod.structure.LodStructures.gather(x * size, z * size, (x + 1) * size, (z + 1) * size, 1 << level, stop::getAsBoolean);
        return feet == null ? null : !feet.isEmpty();
    }
}
