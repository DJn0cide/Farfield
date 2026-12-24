package com.farfield.mod;

import com.farfield.core.FarTile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.blending.Blender;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * Any world the game makes from noise (its own Overworld, Nether and End, and those of data packs and mods): the ground from {@link NoiseField}, its blocks from the
 * world's own surface rules, trees from {@link Trees}. Caves, ravines and structures are left out until somebody has been there. Superflat worlds and generators of
 * another kind are asked for whole columns.
 */
final class NoiseLand implements Land {
    /** Blocks looked up under a top; more on a slope, down to where the next column begins. */
    private static final int SKIN = 4, CLIFF = 16;
    /** Under a ceiling nobody sees farther than the squares up to this level: 8 km. */
    private static final int LAST_UNDER_CEILING = 4;
    /** So thick, nothing below it is seen from above. */
    private static final int SOLID = 24;
    private static final double RADIUS = 398_000, FLAT = 1e9;

    private final ServerLevel level;
    private final ChunkGenerator generator;
    private final RandomState random;
    private final NoiseGeneratorSettings settings;           // null: whole columns
    private final boolean sky, ceiling;
    private final int minY, maxY;
    private final long seed;
    private final Registry<Biome> biomes;
    private final Map<Holder<Biome>, Trees> trees = new ConcurrentHashMap<>();

    private NoiseLand(ServerLevel level) {
        this.level = level;
        generator = level.getChunkSource().getGenerator();
        random = level.getChunkSource().randomState();
        settings = generator instanceof NoiseBasedChunkGenerator n ? n.generatorSettings().value() : null;
        sky = level.dimensionType().hasSkyLight();
        ceiling = level.dimensionType().hasCeiling();
        minY = level.getMinBuildHeight(); maxY = level.getMaxBuildHeight();
        seed = level.getSeed();
        biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
    }

    static Land of(ServerLevel level) {
        return level.getChunkSource().getGenerator() instanceof net.minecraft.world.level.levelgen.DebugLevelSource ? null : new NoiseLand(level);
    }

    @Override public double radius() { return sky ? RADIUS : FLAT; }
    @Override public double latitude(double z) { return 40; }
    @Override public int floor() { return minY; }
    @Override public String about() {
        String kind = generator instanceof NoiseBasedChunkGenerator n ? n.generatorSettings().unwrapKey().map(k -> k.location().toString()).orElse("noise") : generator.getClass().getName();
        return kind + ", seed " + seed;
    }
    @Override public Maker maker() { return new Columns(); }

    private Trees trees(Holder<Biome> b) {
        Trees t = trees.get(b);
        if (t == null) {
            try { t = Trees.of(generator.getBiomeGenerationSettings(b).features()); } catch (RuntimeException e) { t = Trees.NONE; }
            trees.put(b, t);
        }
        return t;
    }

    private final class Columns implements Maker {
        private static final int N = FarTile.N;
        private final int air = Block.getId(Blocks.AIR.defaultBlockState()), snow = Block.getId(Blocks.SNOW_BLOCK.defaultBlockState()), ice = Block.getId(Blocks.ICE.defaultBlockState());
        private final FarTile.Builder b = new FarTile.Builder();
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        private final Trees.Column tree = new Trees.Column();
        // of a square of samples: solid stretches of every column from above, two numbers each (bottom, top)
        private int[] spans = new int[N * N * 4];
        private final int[] first = new int[N * N + 1], tops = new int[N * N];
        // of a row of samples: runs from above (bottom, top, block), tints
        private int[][] runs = new int[N][3 * 32];
        private final int[] used = new int[N];
        private final int[][] tints = new int[N][3];
        private int col;

        private final NoiseField field;
        private final BlockState rock, fluid;
        private final int rockId, fluidId, sea;
        /** The whole column is looked at: a world of caves or islands. */
        private final boolean whole;
        private final SurfaceRules.Context at;
        private final SurfaceRules.SurfaceRule rule;
        private Holder<Biome> biome;
        private int column, hereX, hereZ, across, step;     // the one whose surface is asked for
        private final Holder<Biome>[] near;                 // biomes asked for before
        private final long[] nearKeys = new long[1024];

        @SuppressWarnings("unchecked") Columns() {
            near = new Holder[1024];
            Arrays.fill(nearKeys, Long.MIN_VALUE);
            if (settings == null) { field = null; rock = fluid = null; rockId = fluidId = sea = 0; whole = true; at = null; rule = null; return; }
            field = new NoiseField(settings, random, seed, generator.getBiomeSource(), minY, maxY);
            rock = settings.defaultBlock(); fluid = settings.defaultFluid();
            rockId = Block.getId(rock); fluidId = fluid.isAir() ? air : Block.getId(fluid.getBlock().defaultBlockState());
            sea = settings.seaLevel();
            whole = !sky || settings.noiseRouter().depth().minValue() == settings.noiseRouter().depth().maxValue();
            var chunk = new ProtoChunk(new ChunkPos(0, 0), UpgradeData.EMPTY, level, biomes, null) {
                /** For the rule of steep slopes: it asks for the columns beside, within the chunk. */
                @Override public int getHeight(Heightmap.Types type, int x, int z) { return beside(x - (hereX & 15), z - (hereZ & 15)); }
            };
            var noise = new NoiseChunk(1, random, 0, 0, settings.noiseSettings(), DensityFunctions.BeardifierMarker.INSTANCE, settings, (x, y, z) -> null, Blender.empty()) {
                /** Only tops are asked for, and they are never under the surface. */
                @Override public int preliminarySurfaceLevel(int x, int z) { return minY - 64; }
            };
            at = new SurfaceRules.Context(random.surfaceSystem(), random, chunk, noise, p -> biome, biomes, new WorldGenerationContext(generator, level));
            rule = settings.surfaceRule().apply(at);
        }

        private int beside(int dx, int dz) {
            int x = column % across, z = column / across, x0 = Math.max(x - 1, 0), x1 = Math.min(x + 1, across - 1), z0 = Math.max(z - 1, 0), z1 = Math.min(z + 1, across - 1);
            double sx = (tops[z * across + x1] - tops[z * across + x0]) / (double) ((x1 - x0) * step), sz = (tops[z1 * across + x] - tops[z0 * across + x]) / (double) ((z1 - z0) * step);
            return (int) Math.round(tops[column] + dx * sx + dz * sz);
        }

        @Override public boolean complete() { return true; }
        @Override public Boolean structures(int level, int x, int z, BooleanSupplier stop) { return false; }
        @Override public FarTile makeCaves(int level, int x, int z) { return FarTile.empty(FarTile.CAVES + level, x, z); }
        @Override public FarTile make(int level, int x, int z, boolean wait) { return make(level, x, z, 1 << level); }
        @Override public FarTile makeRough(int level, int x, int z) { return make(level, x, z, Math.max(8, 2 << level)); }

        private FarTile make(int level, int x, int z, int step) {
            if (ceiling && level > LAST_UNDER_CEILING) return FarTile.empty(level, x, z);
            int size = N << level, x0 = x * size, z0 = z * size, n = size / step, wide = N / n;
            this.step = step; across = n;
            b.begin();
            if (field != null) spans(x0, z0, n);
            for (int k = 0; k < n; k++) {
                for (int i = 0; i < n; i++) {
                    col = i; used[i] = 0;
                    int px = x0 + i * step + step / 2, pz = z0 + k * step + step / 2;
                    if (field != null) blocks(k * n + i, px, pz); else asked(px, pz);
                }
                for (int j = 0; j < wide; j++) for (int i = 0; i < N; i++) {
                    int c = (k * wide + j) * N + i, s = i / wide;
                    b.tints(c, tints[s][0], tints[s][1], tints[s][2]);
                    for (int r = used[s] - 3; r >= 0; r -= 3) b.run(c, runs[s][r], runs[s][r + 1], runs[s][r + 2]);
                }
            }
            return b.build(level, x, z);
        }

        // ---- the ground's shape
        private void spans(int x0, int z0, int n) {
            field.square(x0, z0, n, step);
            int at = 0, h = field.cellHeight, stride = !whole && step >= 4 ? 2 : 1, thick = step >= 4 ? h : SOLID;
            for (int c = 0; c < n * n; c++) {
                int x = x0 + c % n * step + step / 2, z = z0 + c / n * step + step / 2, j = field.high - 1, open = Integer.MIN_VALUE;
                first[c] = at;
                tops[c] = minY;
                if (!whole) while (j > 0 && field.depth(x, field.minY + j * h, z) < -0.75) j--;      // a hundred blocks above the land: peaks stay below
                boolean above = field.solid(x, field.minY + j * h, z);
                if (above) open = Math.min(field.minY + j * h + 1, field.maxY);
                for (int by = above ? 1 : stride; j > 0; ) {                                      // through the air two cells at a time, then back to the one left out
                    j -= Math.min(by, j);
                    int y = field.minY + j * h;
                    boolean here = field.solid(x, y, z);
                    if (here && !above && by == 2 && field.solid(x, y + h, z)) { j++; y += h; }
                    by = here ? 1 : stride;
                    if (here != above) {                                                            // the edge lies between: from above, block by block
                        int e = y + h - 1;
                        while (e > y && field.solid(x, e, z) == above) e--;
                        if (here) open = e + 1;
                        else { at = span(at, e + 1, open); open = Integer.MIN_VALUE; }
                        above = here;
                    }
                    if (!whole && open != Integer.MIN_VALUE && open - y >= thick) break;
                }
                if (open != Integer.MIN_VALUE) at = span(at, minY, open);
                if (at > first[c]) tops[c] = spans[first[c] + 1];
            }
            first[n * n] = at;
        }

        private int span(int at, int bottom, int top) {
            if (top <= bottom) return at;
            if (at + 2 > spans.length) spans = Arrays.copyOf(spans, spans.length * 2);
            spans[at] = bottom; spans[at + 1] = top;
            return at + 2;
        }

        // ---- its blocks
        private void run(int bottom, int top, int block) {
            if (top <= bottom || block == air) return;
            int[] r = runs[col];
            int n = used[col];
            if (n > 0 && r[n - 3] == top && r[n - 1] == block) { r[n - 3] = bottom; return; }
            if (n + 3 > r.length) r = runs[col] = Arrays.copyOf(r, r.length * 2);
            r[n] = bottom; r[n + 1] = top; r[n + 2] = block;
            used[col] = n + 3;
        }

        private void blocks(int c, int x, int z) {
            column = c;
            int gap = maxY;                                       // where the air over the next ground begins
            hereX = x; hereZ = z;
            at.updateXZ(x, z);
            if (first[c] == first[c + 1]) { if (sky) tint(x, Math.max(minY, sea), z); if (sea > minY) run(minY, sea, fluidId); return; }
            tint(x, spans[first[c] + 1], z);
            for (int s = first[c]; s < first[c + 1]; s += 2) {
                int bottom = spans[s], top = spans[s + 1];
                biome = biome(x, top, z);
                Biome b = biome.value();
                boolean wet = top < Math.min(sea, gap) && fluidId != air, snowy = sky && !wet && b.hasPrecipitation() && b.coldEnoughToSnow(pos.set(x, top, z));
                if (wet) {
                    int w = Math.min(sea, gap);
                    if (sky && w == sea && fluid.is(Blocks.WATER) && !b.warmEnoughToRain(pos.set(x, w - 1, z))) { run(w - 1, w, ice); w--; }
                    run(top, w, fluidId);
                }
                BlockState ground = block(x, top - 1, z, 1, top - bottom, wet ? Math.min(sea, gap) : Integer.MIN_VALUE);
                if (!wet && top + 4 < gap && (ground.is(BlockTags.DIRT) || ground.is(BlockTags.NYLIUM)) && trees(biome).at(seed, x, z, tree)) {
                    if (step >= 4) tree.from /= 2;                 // wide columns: the next trees' crowns hide the trunks
                    int to = Math.min(top + Math.max(tree.to, tree.trunk), gap);
                    if (tree.to > 0) {
                        if (snowy && tree.to - tree.from > 1) run(to - 1, to--, snow);
                        run(top + tree.from, to, tree.leaf);
                    }
                    if (tree.trunk > 0) run(top, Math.min(tree.to > 0 ? top + tree.from : top + tree.trunk, to), tree.log);
                }
                run(top - 1, top, snowy ? snow : Block.getId(ground));
                int low = Math.max(bottom, top - Math.clamp(top - lowest(c), SKIN, CLIFF)), y = top - 2;
                for (; y >= low; y--) run(y, y + 1, Block.getId(block(x, y, z, top - y, y - bottom + 1, wet ? Math.min(sea, gap) : Integer.MIN_VALUE)));
                y++;                                              // the lowest block that was asked for
                if (whole && bottom > minY && y > bottom) {       // its underside is seen, too
                    int up = Math.min(bottom + 2, y);
                    run(up, y, rockId);
                    for (int u = up - 1; u >= bottom; u--) run(u, u + 1, Block.getId(block(x, u, z, top - u, u - bottom + 1, Integer.MIN_VALUE)));
                } else run(bottom, y, rockId);
                gap = bottom;
            }
            if (gap > minY && sea > minY) run(minY, Math.min(sea, gap), fluidId);
        }

        private int lowest(int c) {
            int x = c % across, z = c / across, l = tops[c];
            if (x > 0) l = Math.min(l, tops[c - 1]);
            if (x < across - 1) l = Math.min(l, tops[c + 1]);
            if (z > 0) l = Math.min(l, tops[c - across]);
            if (z < across - 1) l = Math.min(l, tops[c + across]);
            return l;
        }

        private BlockState block(int x, int y, int z, int fromTop, int fromBottom, int water) {
            at.updateY(fromTop, fromBottom, water, x, y, z);
            BlockState s = rule.tryApply(x, y, z);
            return s == null ? rock : s;
        }

        private Holder<Biome> biome(int x, int y, int z) {
            long key = BlockPos.asLong(x >> 2, y >> 2, z >> 2);
            int slot = (int) (key * 0x9E3779B97F4A7C15L >>> 54);
            if (nearKeys[slot] != key) { near[slot] = field.biome(x, y, z); nearKeys[slot] = key; }
            return near[slot];
        }

        private void tint(int x, int y, int z) {
            Biome v = (field == null ? generator.getBiomeSource().getNoiseBiome(x >> 2, y >> 2, z >> 2, random.sampler()) : biome(x, y, z)).value();
            tints[col][0] = v.getGrassColor(x, z); tints[col][1] = v.getFoliageColor(); tints[col][2] = v.getWaterColor();
        }

        /** Of a generator that is not known: what it says itself. */
        private void asked(int x, int z) {
            NoiseColumn c = generator.getBaseColumn(x, z, level, random);
            int top = Integer.MIN_VALUE;
            for (int y = maxY - 1; y >= minY; y--) {
                BlockState s = c.getBlock(y);
                if (s.isAir()) continue;
                if (top == Integer.MIN_VALUE) top = y + 1;
                run(y, y + 1, Block.getId(s));
            }
            tint(x, Math.max(top, minY), z);
        }
    }
}
