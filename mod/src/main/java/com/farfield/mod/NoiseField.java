package com.farfield.mod;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Is there ground at a block? The game's own density functions, asked without a chunk. The game works them out at the corners of its noise cells (4 x 8 x 4 blocks in the
 * Overworld) and goes straight in between; so does this, so what it says is what a chunk gets before caves are carved into it. One per thread.
 */
final class NoiseField {
    /** The End's islands: the game looks at 25 x 25 chunks around every column, mostly the same ones as for the column before. */
    private static final class Islands extends SimplexNoise {
        private static final int WIDE = 512, DEEP = 64;           // columns come row by row: some 25 rows are asked for at a time
        private final SimplexNoise in;
        private final long[] keys = new long[WIDE * DEEP];
        private final double[] values = new double[WIDE * DEEP];
        Islands(SimplexNoise in) { super(new LegacyRandomSource(0)); this.in = in; Arrays.fill(keys, Long.MIN_VALUE); }

        @Override public double getValue(double x, double y) {
            int i = (int) x, k = (int) y;
            if (i != x || k != y) return in.getValue(x, y);
            long key = (long) i << 32 | k & 0xFFFFFFFFL;
            int slot = (k & DEEP - 1) * WIDE + (i & WIDE - 1);
            if (keys[slot] == key) return values[slot];
            keys[slot] = key;
            return values[slot] = in.getValue(x, y);
        }
    }

    /** Where the functions are asked. */
    private static final class At implements DensityFunction.FunctionContext {
        int x, y, z;
        @Override public int blockX() { return x; }
        @Override public int blockY() { return y; }
        @Override public int blockZ() { return z; }
    }

    /** Remembers the last answers by block column (or by 4 x 4 blocks), for functions that do not ask for the height. */
    private static final class Flat extends Wrapped {
        private static final int SLOTS = 1 << 13;
        private final boolean coarse;
        private final long[] keys = new long[SLOTS];
        private final double[] values = new double[SLOTS];
        private final At at = new At();

        Flat(DensityFunction in, boolean coarse) { super(in); this.coarse = coarse; Arrays.fill(keys, Long.MIN_VALUE); }

        @Override public double compute(FunctionContext c) {
            int x = c.blockX(), z = c.blockZ();
            if (coarse) { x = x >> 2 << 2; z = z >> 2 << 2; }
            long key = (long) x << 32 | z & 0xFFFFFFFFL;
            int slot = (int) ((key * 0x9E3779B97F4A7C15L ^ (key >>> 32) * 0xD6E8FEB86659FD93L) >>> 51);
            if (keys[slot] == key) return values[slot];
            at.x = x; at.y = coarse ? 0 : c.blockY(); at.z = z;
            double v = in.compute(at);
            keys[slot] = key;
            return values[slot] = v;
        }
    }

    private static final class Last extends Wrapped {
        private int x = Integer.MIN_VALUE, y, z;
        private double value;
        Last(DensityFunction in) { super(in); }
        @Override public double compute(FunctionContext c) {
            if (c.blockX() != x || c.blockY() != y || c.blockZ() != z) { value = in.compute(c); x = c.blockX(); y = c.blockY(); z = c.blockZ(); }
            return value;
        }
    }

    /** The lesser of two. Air is air: how far below nothing the caves would take it nobody asks, and they cost more than all the rest. */
    private static final class Least extends Wrapped {
        private final DensityFunction other;
        Least(DensityFunction in, DensityFunction other) { super(in); this.other = other; }
        @Override public double compute(FunctionContext c) { double v = in.compute(c); return v <= 0 || v < other.minValue() ? v : Math.min(v, other.compute(c)); }
        @Override public double minValue() { return Math.min(in.minValue(), other.minValue()); }
        @Override public double maxValue() { return Math.min(in.maxValue(), other.maxValue()); }
    }

    /** Known at the corners of the cells, straight in between. */
    private final class Corners extends Wrapped {
        float[] values = new float[0];
        private final At at = new At();
        Corners(DensityFunction in) { super(in); }

        private double corner(int i, int k, int j) {
            int n = (k * wide + i) * high + j;
            float v = values[n];
            if (v != v) {
                at.x = x0 + i * apart; at.y = minY + j * cellHeight; at.z = z0 + k * apart;
                values[n] = v = (float) in.compute(at);
            }
            return v;
        }

        private double column(int i, int k, int j, double fy) {
            double a = corner(i, k, j);
            return fy == 0 ? a : a + (corner(i, k, j + 1) - a) * fy;
        }

        @Override public double compute(FunctionContext c) {
            int dx = c.blockX() - x0, dy = c.blockY() - minY, dz = c.blockZ() - z0;
            int i = Math.floorDiv(dx, apart), j = Math.floorDiv(dy, cellHeight), k = Math.floorDiv(dz, apart);
            if (i < 0 || k < 0 || j < 0 || i >= wide || k >= wide || j >= high) return in.compute(c);
            double fx = (dx - i * apart) / (double) apart, fy = (dy - j * cellHeight) / (double) cellHeight, fz = (dz - k * apart) / (double) apart;
            if (fy != 0 && j + 1 >= high || fx != 0 && i + 1 >= wide || fz != 0 && k + 1 >= wide) return in.compute(c);
            double a = column(i, k, j, fy);
            if (fx != 0) a += (column(i + 1, k, j, fy) - a) * fx;
            if (fz == 0) return a;
            double b = column(i, k + 1, j, fy);
            if (fx != 0) b += (column(i + 1, k + 1, j, fy) - b) * fx;
            return a + (b - a) * fz;
        }
    }

    private abstract static class Wrapped implements DensityFunction.SimpleFunction {
        final DensityFunction in;
        Wrapped(DensityFunction in) { this.in = in; }
        @Override public double minValue() { return in.minValue(); }
        @Override public double maxValue() { return in.maxValue(); }
        @Override public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> codec() { throw new UnsupportedOperationException(); }
    }

    final int minY, maxY, cellWidth, cellHeight, high;
    private final DensityFunction ground, depth;
    private final Climate.Sampler climate;
    private final BiomeSource biomes;
    private final List<Corners> corners = new ArrayList<>();
    private final Map<DensityFunction, DensityFunction> known = new HashMap<>();
    private final At at = new At();
    private int x0, z0, apart = 4, wide;

    NoiseField(NoiseGeneratorSettings settings, RandomState random, long seed, BiomeSource biomes, int minY, int maxY) {
        var n = settings.noiseSettings();
        this.minY = Math.max(minY, n.minY());
        this.maxY = Math.min(maxY, n.minY() + n.height());
        cellWidth = n.getCellWidth(); cellHeight = n.getCellHeight();
        high = (this.maxY - this.minY) / cellHeight + 1;
        this.biomes = biomes;
        var r = settings.noiseRouter();
        DensityFunction.Visitor v = new Seeds(settings.useLegacyRandomSource(), random, seed);
        ground = r.finalDensity().mapAll(v);
        depth = r.depth().mapAll(v);
        // what is not chosen by climate asks for the world's own sampler (Fabric hangs the End's seed on it)
        climate = !(biomes instanceof net.minecraft.world.level.biome.MultiNoiseBiomeSource) ? random.sampler() : new Climate.Sampler(r.temperature().mapAll(v), r.vegetation().mapAll(v), r.continents().mapAll(v), r.erosion().mapAll(v), depth, r.ridges().mapAll(v), settings.spawnTarget());
        known.clear();
    }

    /**
     * Gives the settings' functions this world's noises, as RandomState does, and puts the memories in. RandomState's own are of no use here: C2ME turns them
     * into code that takes no other memories than its own.
     */
    private final class Seeds implements DensityFunction.Visitor {
        private final boolean legacy;
        private final RandomState random;
        private final long seed;
        Seeds(boolean legacy, RandomState random, long seed) { this.legacy = legacy; this.random = random; this.seed = seed; }

        @Override public DensityFunction apply(DensityFunction f) { return known.computeIfAbsent(f, k -> remember(wired(k))); }

        private DensityFunction wired(DensityFunction f) {
            if (f instanceof BlendedNoise b) return b.withNewRandom(legacy ? new LegacyRandomSource(seed) : random.random.fromHashOf(ResourceLocation.withDefaultNamespace("terrain")));
            // looks at 625 places and never at the height, which the game's own router does not say
            if (!(f instanceof DensityFunctions.EndIslandDensityFunction)) return f;
            var end = new DensityFunctions.EndIslandDensityFunction(seed);
            end.islandNoise = new Islands(end.islandNoise);
            return new Flat(end, false);
        }

        @SuppressWarnings("deprecation") @Override public DensityFunction.NoiseHolder visitNoise(DensityFunction.NoiseHolder h) {
            var data = h.noiseData();
            if (legacy) {
                var biome = new NormalNoise.NoiseParameters(-7, 1.0, 1.0);
                if (data.is(Noises.TEMPERATURE)) return new DensityFunction.NoiseHolder(data, NormalNoise.createLegacyNetherBiome(new LegacyRandomSource(seed), biome));
                if (data.is(Noises.VEGETATION)) return new DensityFunction.NoiseHolder(data, NormalNoise.createLegacyNetherBiome(new LegacyRandomSource(seed + 1), biome));
                if (data.is(Noises.SHIFT)) return new DensityFunction.NoiseHolder(data, NormalNoise.create(random.random.fromHashOf(Noises.SHIFT.location()), new NormalNoise.NoiseParameters(0, 0.0)));
            }
            return new DensityFunction.NoiseHolder(data, random.getOrCreateNoise(data.unwrapKey().orElseThrow()));
        }
    }

    private DensityFunction remember(DensityFunction f) {
        if (f instanceof DensityFunctions.HolderHolder h) return h.function().value();          // only a name around a function that has been through here
        if (f instanceof DensityFunctions.TwoArgumentSimpleFunction t && t.type() == DensityFunctions.TwoArgumentSimpleFunction.Type.MIN) return new Least(t.argument1(), t.argument2());
        if (!(f instanceof DensityFunctions.MarkerOrMarked m)) return f;
        switch (m.type()) {
            case Interpolated -> { Corners c = new Corners(m.wrapped()); corners.add(c); return c; }
            case FlatCache -> { return new Flat(m.wrapped(), true); }
            case Cache2D -> { return new Flat(m.wrapped(), false); }
            default -> { return new Last(m.wrapped()); }
        }
    }

    /** From now on columns of this square are asked for: n a side, step blocks wide, each looked at in its middle ({@link NoiseLand} does it so, too). */
    void square(int x, int z, int n, int step) {
        boolean far = step >= 2 * cellWidth;             // the middle of every column is a corner of cells: nothing lies in between
        x0 = far ? x + step / 2 : x; z0 = far ? z + step / 2 : z;
        apart = far ? step : cellWidth;
        wide = far ? n : (n * step + cellWidth - 1) / cellWidth + 1;
        int size = wide * wide * high;
        for (Corners c : corners) {
            if (c.values.length < size) c.values = new float[size];
            Arrays.fill(c.values, 0, size, Float.NaN);
        }
    }

    boolean solid(int x, int y, int z) { at.x = x; at.y = y; at.z = z; return ground.compute(at) > 0; }

    /** The game's own measure of how deep under the land a block is: 0 at about the ground, 1 is 128 blocks. Always 0 where the world has no such thing. */
    double depth(int x, int y, int z) { at.x = x; at.y = y; at.z = z; return depth.compute(at); }

    Holder<Biome> biome(int x, int y, int z) { return biomes.getNoiseBiome(x >> 2, y >> 2, z >> 2, climate); }
}
