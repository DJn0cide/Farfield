package com.farfield.mod;

import com.farfield.core.Daylight;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.ticks.ProtoChunkTicks;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.function.BooleanSupplier;

/**
 * Real chunks for far land that never enter the world: the game's own steps up to the plants and structures, run on chunks nobody else knows. Nothing is saved, ticked,
 * lit or sent, and the level hears of nothing (docs/ahead.md). One square of {@link #SIDE} x SIDE chunks at a time, on one thread; each step needs the one before farther out.
 */
final class PrivateChunks {
    /** Chunks along a side: 4 x 4 of the finest tiles. Larger squares have less border to make for nothing, smaller ones are done sooner. */
    static final int SIDE = 16;
    /** Around the square: plants and buildings reach over from the next chunk; those want land one farther, that biomes one farther, all want structures 8 farther. */
    private static final int PLANTS = 1, LAND = 2, BIOMES = 3, STARTS = BIOMES + 8, WIDE = SIDE + 2 * STARTS;

    private final ServerLevel level;
    private final ChunkGenerator generator;
    private final LevelChunkSection[] empty;                 // of all the chunks that only say which structures start there
    private final Holder[] holders = new Holder[WIDE * WIDE];
    private byte[] taken = new byte[0];                      // by block state: 1 + how much light it takes
    private int x0, z0;

    PrivateChunks(ServerLevel level) {
        this.level = level;
        generator = level.getChunkSource().getGenerator();
        empty = new LevelChunkSection[level.getSectionsCount()];
        Arrays.fill(empty, new LevelChunkSection(level.registryAccess().registryOrThrow(Registries.BIOME)));
    }

    /** A chunk that is always as far as the step before left it. */
    private static final class Holder extends GenerationChunkHolder {
        private final ProtoChunk chunk;
        Holder(ProtoChunk chunk) { super(chunk.getPos()); this.chunk = chunk; }
        @Override public ChunkAccess getChunkIfPresentUnchecked(ChunkStatus s) { return chunk; }
        @Override public ChunkAccess getChunkIfPresent(ChunkStatus s) { return chunk; }
        @Override public ChunkAccess getLatestChunk() { return chunk; }
        @Override public ChunkStatus getPersistedStatus() { return chunk.getPersistedStatus(); }
        @Override public ChunkStatus getLatestStatus() { return chunk.getPersistedStatus(); }
        @Override public int getTicketLevel() { return 33; }
        @Override public int getQueueLevel() { return 33; }
    }

    /** The game's own region tells the level of every block (beds and bells are noted down and saved) and throws items into it. */
    private static final class Region extends WorldGenRegion {
        Region(ServerLevel level, StaticCache2D<GenerationChunkHolder> around, ChunkStep step, ChunkAccess of) { super(level, around, step, of); }

        @Override public boolean isOldChunkAround(ChunkPos p, int r) { return false; }       // looks into the world's files

        @Override public boolean destroyBlock(BlockPos p, boolean drops, Entity by, int left) {
            return !getBlockState(p).isAir() && setBlock(p, Blocks.AIR.defaultBlockState(), 3, left);
        }

        @Override public boolean setBlock(BlockPos p, BlockState s, int flags, int left) {
            if (!ensureCanWrite(p)) return false;
            ChunkAccess c = getChunk(p);
            BlockState before = c.setBlockState(p, s, false);
            if (s.hasBlockEntity() && s.getBlock() instanceof EntityBlock) {
                var t = new net.minecraft.nbt.CompoundTag();
                t.putInt("x", p.getX()); t.putInt("y", p.getY()); t.putInt("z", p.getZ());
                t.putString("id", "DUMMY");
                c.setBlockEntityNbt(t);
            } else if (before != null && before.hasBlockEntity()) c.removeBlockEntity(p);
            return true;
        }
    }

    /**
     * On a {@link PrivateThread} only. The square whose first chunk is (cx, cz): SIDE x SIDE chunks as the reader wants them, row by row; null when stop said so. Takes seconds.
     * A step that fails (some mod wants a real world) is an exception, and nothing is left of it.
     */
    ChunkReader.Source[] make(int cx, int cz, BooleanSupplier stop) {
        ChunkReader.Source[][] out = new ChunkReader.Source[1][];
        Runnable steps = () -> out[0] = steps(cx, cz, stop);
        PrivateThread thread = (PrivateThread) Thread.currentThread();
        thread.makes = this;
        try { if (Farfield.GEOFORGE) GeoLand.apart(steps); else steps.run(); } finally { thread.makes = null; Arrays.fill(holders, null); }
        return out[0];
    }

    private ChunkReader.Source[] steps(int cx, int cz, BooleanSupplier stop) {
        x0 = cx - STARTS; z0 = cz - STARTS;
        var biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        boolean structures = level.getServer().getWorldData().worldGenOptions().generateStructures();
        var source = level.getChunkSource();
        for (int i = 0; i < holders.length; i++) {
            int x = i % WIDE, z = i / WIDE;
            boolean land = inside(x, z, BIOMES);
            holders[i] = new Holder(new ProtoChunk(new ChunkPos(x0 + x, z0 + z), UpgradeData.EMPTY, land ? null : empty.clone(), new ProtoChunkTicks<>(), new ProtoChunkTicks<>(), level, biomes, null));
        }
        for (Holder h : holders) {
            if (stop.getAsBoolean()) return null;
            if (structures) generator.createStructures(level.registryAccess(), source.getGeneratorState(), level.structureManager(), h.chunk, level.getStructureManager());
            h.chunk.setPersistedStatus(ChunkStatus.STRUCTURE_STARTS);
        }
        Step[] all = {
            (region, sm, c) -> generator.createReferences(region, sm, c),
            (region, sm, c) -> generator.createBiomes(source.randomState(), Blender.empty(), sm, c).join(),
            (region, sm, c) -> generator.fillFromNoise(Blender.empty(), source.randomState(), sm, c).join(),
            (region, sm, c) -> generator.buildSurface(region, sm, source.randomState(), c),
            (region, sm, c) -> generator.applyCarvers(region, level.getSeed(), source.randomState(), level.getBiomeManager(), sm, c, GenerationStep.Carving.AIR),
            (region, sm, c) -> {
                Heightmap.primeHeightmaps(c, EnumSet.of(Heightmap.Types.MOTION_BLOCKING, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Heightmap.Types.OCEAN_FLOOR, Heightmap.Types.WORLD_SURFACE));
                generator.applyBiomeDecoration(region, c, sm);
            }};
        ChunkStatus[] to = {ChunkStatus.STRUCTURE_REFERENCES, ChunkStatus.BIOMES, ChunkStatus.NOISE, ChunkStatus.SURFACE, ChunkStatus.CARVERS, ChunkStatus.FEATURES};
        int[] far = {BIOMES, BIOMES, LAND, LAND, LAND, PLANTS};
        for (int s = 0; s < all.length; s++) {
            ChunkStep step = ChunkPyramid.GENERATION_PYRAMID.getStepTo(to[s]);
            int reach = step.directDependencies().size() - 1;
            for (int z = STARTS - far[s]; z < WIDE - STARTS + far[s]; z++) for (int x = STARTS - far[s]; x < WIDE - STARTS + far[s]; x++) {
                if (stop.getAsBoolean()) return null;
                ProtoChunk c = holders[z * WIDE + x].chunk;
                // some features look a chunk farther than the game lets them; the holders beyond are there, so nothing has to be made up
                var region = new Region(level, StaticCache2D.create(x0 + x, z0 + z, reach, (px, pz) -> holders[(pz - z0) * WIDE + px - x0]), step, c);
                all[s].run(region, level.structureManager().forWorldGenRegion(region), c);
                c.setPersistedStatus(to[s]);
            }
        }
        return stop.getAsBoolean() ? null : read();
    }

    boolean of(ServerLevel l) { return l == level; }

    ChunkAccess chunk(int x, int z) {
        x -= x0; z -= z0;
        if (x < 0 || z < 0 || x >= WIDE || z >= WIDE) throw new IllegalStateException("a chunk outside the private ones was asked for: " + (x + x0) + " " + (z + z0));
        return holders[z * WIDE + x].chunk;
    }

    private interface Step { void run(WorldGenRegion region, StructureManager sm, ProtoChunk c); }

    private static boolean inside(int x, int z, int around) {
        return Math.min(x, z) >= STARTS - around && Math.max(x, z) < WIDE - STARTS + around;
    }

    // ---- as the reader wants them
    private ChunkReader.Source[] read() {
        int wide = SIDE + 2 * PLANTS, across = wide * 16, first = STARTS - PLANTS, minY = level.getMinBuildHeight();
        Daylight light = null;
        if (level.dimensionType().hasSkyLight()) {
            int[] tops = new int[across * across];
            for (int z = 0; z < across; z++) for (int x = 0; x < across; x++)
                tops[z * across + x] = holders[(first + (z >> 4)) * WIDE + first + (x >> 4)].chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) - minY;
            light = new Daylight(wide, level.getSectionsCount(), tops, (x, z, s) -> taken(holders[(first + z) * WIDE + first + x].chunk.getSection(s)));
        }
        var out = new ChunkReader.Source[SIDE * SIDE];
        for (int i = 0; i < out.length; i++) {
            int x = i % SIDE, z = i / SIDE;
            ProtoChunk c = holders[(STARTS + z) * WIDE + STARTS + x].chunk;
            var s = out[i] = new ChunkReader.Source(c.getPos(), minY, c.getSectionsCount());
            for (int k = 0; k < s.sections; k++) {
                LevelChunkSection of = c.getSection(k);
                if (!of.hasOnlyAir()) s.blocks[k] = of.getStates();
                s.biomes[k] = of.getBiomes();
                if (light == null) continue;
                byte[] n = light.nibbles(x + PLANTS, z + PLANTS, k);
                if (n != null) s.light[k] = new DataLayer(n);
                else s.even[k] = light.even(x + PLANTS, z + PLANTS, k);
            }
            for (int k = 0; k < 256; k++) {
                s.surface[k] = c.getHeight(Heightmap.Types.WORLD_SURFACE, k & 15, k >> 4);
                s.ground[k] = Math.min(c.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, k & 15, k >> 4), c.getHeight(Heightmap.Types.OCEAN_FLOOR, k & 15, k >> 4));
            }
        }
        return out;
    }

    private byte[] taken(LevelChunkSection s) {
        if (s.hasOnlyAir()) return null;
        PalettedContainer<BlockState> states = s.getStates();
        byte[] out = new byte[4096];
        BlockState last = null;
        byte t = 0;
        for (int i = 0; i < 4096; i++) {
            BlockState b = states.get(i & 15, i >> 8, i >> 4 & 15);
            if (b != last) t = taken(last = b);
            out[i] = t;
        }
        return out;
    }

    private byte taken(BlockState b) {
        int id = Block.getId(b);
        if (id >= taken.length) taken = Arrays.copyOf(taken, Math.max(id + 1, taken.length * 2));
        if (taken[id] == 0) {
            int l = 0;
            try { l = b.getLightBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO); } catch (RuntimeException e) { /* a block that wants a real world: as air */ }
            taken[id] = (byte) (1 + Math.clamp(l, 0, 15));
        }
        return (byte) (taken[id] - 1);
    }
}
