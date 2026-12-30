package com.farfield.mod;

import com.farfield.core.RealTile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

import java.util.Arrays;

/**
 * A real chunk as columns of far land: what can be seen from outside. Rooms and caves the daylight does not reach are filled, and so is what lies deeper than
 * any neighbour's ground. Reads while the game may be changing the chunk: a block is the old or the new one, and a change marks the chunk again.
 */
final class ChunkReader {
    /** Air with less daylight than this is inside something. */
    private static final int OPEN = 4;
    /** Real blocks kept under every top; below them stone, down to where a neighbour's ground lets one look. */
    private static final int SKIN = 4;
    /** Dark air under something is filled, but not when it goes down farther than this: a ship in the sky. */
    private static final int SHADE = 24;
    private static final int STONE = Block.getId(Blocks.STONE.defaultBlockState()), WATER = Block.getId(Blocks.WATER.defaultBlockState()),
            SNOW = Block.getId(Blocks.SNOW_BLOCK.defaultBlockState());

    /** What a block becomes: 0 nothing, else its number; SNOWY: colours what it lies on; BUILT: not of the land; PLANT: a flower, grass, a carpet: no body, but seen. */
    private static final int KNOWN = 1 << 31, SNOWY = 1 << 30, BUILT = 1 << 29, PLANT = 1 << 28, NUMBER = PLANT - 1;
    private int[] kinds = new int[1 << 15];

    /** A world without daylight (Nether, End): everything that borders on air may be seen. What lies deeper than {@link #SKIN} blocks is this block; 0: a world with daylight. */
    private final int filling;

    ChunkReader(net.minecraft.server.level.ServerLevel level) {
        BlockState rock = level.getChunkSource().getGenerator() instanceof net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator g ? g.generatorSettings().value().defaultBlock() : Blocks.STONE.defaultBlockState();
        filling = level.dimensionType().hasSkyLight() ? 0 : Block.getId(rock);
    }

    /** The chunk's columns: runs from bottom to top, three numbers each (from, to, block). */
    static final class Columns {
        final int[] start = new int[257], tints = new int[256 * 3];
        final boolean[] built = new boolean[256];
        int[] runs = new int[256 * 3 * 4];

        void give(int c, int to, RealTile.Builder b) {
            b.runs().tints(to, tints[c * 3], tints[c * 3 + 1], tints[c * 3 + 2]);
            for (int i = start[c]; i < start[c + 1]; i++) b.runs().run(to, runs[i * 3], runs[i * 3 + 1], runs[i * 3 + 2]);
            b.mark(to, built[c] ? 255 : 0);
        }
    }

    private int[] ground;
    private int[] down = new int[3 * 1024];                        // a column's runs from top to bottom
    private int found;

    /** What is needed of a chunk, from the game's memory or from its file. Arrays from the lowest section up. */
    static final class Source {
        final ChunkPos pos;
        final int minY, sections;
        final PalettedContainerRO<BlockState>[] blocks;          // null: only air
        final PalettedContainerRO<Holder<Biome>>[] biomes;
        final DataLayer[] light;
        final int[] even;                                        // where a section has no light of its own: the same everywhere in it
        final int[] surface = new int[256], ground = new int[256];         // highest block, highest one under trees and water

        @SuppressWarnings("unchecked") Source(ChunkPos pos, int minY, int sections) {
            this.pos = pos; this.minY = minY; this.sections = sections;
            blocks = new PalettedContainerRO[sections]; biomes = new PalettedContainerRO[sections];
            light = new DataLayer[sections]; even = new int[sections];
        }
    }

    Columns read(LevelChunk chunk) {
        Source in = new Source(chunk.getPos(), chunk.getMinBuildHeight(), chunk.getSectionsCount());
        var sky = chunk.getLevel().getLightEngine().getLayerListener(LightLayer.SKY);
        var at = new BlockPos.MutableBlockPos();
        for (int s = 0; s < in.sections; s++) {
            LevelChunkSection section = chunk.getSection(s);
            if (!section.hasOnlyAir()) in.blocks[s] = section.getStates();
            in.biomes[s] = section.getBiomes();
            var p = SectionPos.of(in.pos, chunk.getSectionYFromSectionIndex(s));
            in.light[s] = sky.getDataLayerData(p);
            if (in.light[s] == null) in.even[s] = sky.getLightValue(at.set(p.minBlockX(), p.minBlockY(), p.minBlockZ()));
        }
        for (int c = 0; c < 256; c++) {
            in.surface[c] = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, c & 15, c >> 4);
            in.ground[c] = Math.min(chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c & 15, c >> 4), chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, c & 15, c >> 4));
        }
        return read(in);
    }

    Columns read(Source in) {
        Columns out = new Columns();
        int minY = in.minY, sections = in.sections;
        ground = in.ground;
        if (down.length < sections * 48) down = new int[sections * 48];
        DataLayer[] light = in.light;
        int[] even = in.even;
        int lowest = 0;                                                      // the lowest section any daylight reaches
        while (lowest < sections && (light[lowest] == null ? even[lowest] < OPEN : light[lowest].isEmpty())) lowest++;
        int total = 0;
        for (int c = 0; c < 256; c++) {
            int x = c & 15, z = c >> 4, top = Math.min(in.surface[c], minY + sections * 16 - 1);
            int bare = Math.min(Math.min(beside(c, x, 1), beside(c, 15 - x, -1)), Math.min(beside(c, z, 16), beside(c, 15 - z, -16)));
            int end = minY + lowest * 16;
            found = 0;
            int skin = 0, last = 0;                                          // real blocks since the last open air; the block before
            boolean snowy = false, first = true;
            int shade = 0;                                                   // dark blocks filled in a row; more than SHADE: left open
            if (filling != 0) out.built[c] = dark(in, x, z, top);
            else for (int y = top; y >= minY; y--) {
                int s = y - minY >> 4;
                boolean deep = skin >= SKIN && y < bare;
                if (deep && y < end) break;                                  // nothing open below: stone to the bottom
                int kind = in.blocks[s] == null ? KNOWN : kind(in.blocks[s].get(x, y & 15, z)), id = kind & NUMBER;
                if ((kind & SNOWY) != 0) { snowy = true; continue; }
                if ((kind & PLANT) != 0) {                                   // a run of its own on the ground, where daylight falls on it
                    if (!snowy && (light[s] == null ? even[s] : light[s].get(x, y & 15, z)) >= OPEN) { add(y, y + 1, id); skin = 0; last = 0; shade = 0; continue; }
                    id = 0;
                }
                if (id == 0) {
                    int l = light[s] == null ? even[s] : light[s].get(x, y & 15, z);
                    if (l >= OPEN) { skin = 0; last = 0; shade = 0; continue; }
                    if (last == 0 || last == WATER) continue;                // a dark place under open air: the crown of a thick tree
                    if (++shade > SHADE) { if (shade == SHADE + 1) cut(y + shade); skin = 0; last = 0; continue; }
                    id = last;
                } else {
                    if (first) { out.built[c] = (kind & BUILT) != 0; first = id == WATER; }
                    if (id != WATER) skin++;
                    shade = 0;
                }
                if (snowy) { if (id != WATER) { add(y, y + 1, SNOW); last = id; snowy = false; continue; } snowy = false; }
                last = id;
                add(y, y + 1, deep && id != WATER ? STONE : id);
            }
            if (found > 0 && filling == 0) {
                int low = down[found * 3 - 3];
                if (low > minY && last != 0 && last != WATER) add(minY, low, STONE);
            }
            if ((total + found) * 3 > out.runs.length) out.runs = Arrays.copyOf(out.runs, Math.max(out.runs.length * 2, (total + found) * 3));
            for (int i = found - 1; i >= 0; i--) System.arraycopy(down, i * 3, out.runs, total++ * 3, 3);
            out.start[c + 1] = total;
            int gx = in.pos.getMinBlockX() + x, gz = in.pos.getMinBlockZ() + z, h = Math.max(top, minY) - minY;
            Biome biome = in.biomes[h >> 4].get(x >> 2, (h & 15) >> 2, z >> 2).value();
            out.tints[c * 3] = biome.getGrassColor(gx, gz); out.tints[c * 3 + 1] = biome.getFoliageColor(); out.tints[c * 3 + 2] = biome.getWaterColor();
        }
        return out;
    }

    private int[] col = new int[0], near = new int[0];

    /** The column without a thought of light, into {@link #down}. Was its highest block built? */
    private boolean dark(Source in, int x, int z, int top) {
        int n = top - in.minY + 1, air = 0;
        if (n <= 0) return false;
        if (col.length < n) { col = new int[n]; near = new int[n]; }
        for (int i = 0; i < n; i++) {
            var b = in.blocks[i >> 4];
            col[i] = b == null ? 0 : kind(b.get(x, i & 15, z)) & ~(KNOWN | SNOWY);
            if ((col[i] & PLANT) != 0) col[i] = 0;
            near[i] = air = col[i] == 0 ? 0 : air + 1;                     // blocks down to the air below
        }
        air = 0;
        for (int i = n - 1; i >= 0; i--) {
            if (col[i] == 0) { air = 0; continue; }
            air++;
            int id = col[i] & NUMBER;
            add(in.minY + i, in.minY + i + 1, Math.min(air, near[i]) > SKIN && (i >= SKIN || air > SKIN) ? filling : id);
        }
        return found > 0 && (col[n - 1] & BUILT) != 0;
    }

    /** Ground of the column {@code by} back; at the chunk's edge as if the slope went on. */
    private int beside(int c, int fromEdge, int by) {
        return fromEdge > 0 ? ground[c - by] : 2 * ground[c] - ground[c + by];
    }

    /** Takes away what lies below y. */
    private void cut(int y) {
        while (found > 0 && down[found * 3 - 2] <= y) found--;
        if (found > 0) down[found * 3 - 3] = Math.max(down[found * 3 - 3], y);
    }

    private void add(int from, int to, int id) {
        if (found > 0 && down[found * 3 - 3] == to && down[found * 3 - 1] == id) { down[found * 3 - 3] = from; return; }
        down[found * 3] = from; down[found * 3 + 1] = to; down[found * 3 + 2] = id;
        found++;
    }

    private final BlockState[] seen = new BlockState[256];
    private final int[] kindOf = new int[256];

    /** The game's table of all blocks is far larger than the processor's cache: the few blocks of a chunk are remembered here. */
    private int kind(BlockState s) {
        int h = s.hashCode(), i = (h ^ h >>> 8 ^ h >>> 16) & 255;
        if (seen[i] == s) return kindOf[i];
        int k = kindAnew(s);
        seen[i] = s;
        return kindOf[i] = k;
    }

    private int kindAnew(BlockState s) {
        int id = Block.getId(s);
        if (id >= kinds.length) kinds = Arrays.copyOf(kinds, Math.max(id + 1, kinds.length * 2));
        int k = kinds[id];
        return k != 0 ? k : (kinds[id] = KNOWN | look(s));
    }

    /** Can nobody look through it, as far land is drawn? Leaves have no holes there. */
    boolean solid(int state) {
        int k = kind(Block.stateById(state)) & ~KNOWN;
        return k != 0 && (k & (PLANT | SNOWY)) == 0 && (k & NUMBER) != WATER;
    }

    private static int look(BlockState s) {
        if (s.isAir()) return 0;
        if (s.getBlock() instanceof SnowLayerBlock) return SNOWY;
        FluidState f = s.getFluidState();
        if (s.getBlock() instanceof LiquidBlock) return f.getType().isSame(Fluids.WATER) ? WATER : Block.getId(s.getBlock().defaultBlockState());
        boolean body = true;
        try {
            var shape = s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            body = !shape.isEmpty() && shape.max(net.minecraft.core.Direction.Axis.Y) > 0.2;
        } catch (RuntimeException e) { /* a block that wants a real world: take it as whole */ }
        if (!body && f.getType().isSame(Fluids.WATER)) return WATER;
        if (!body && s.getLightEmission() < 10 && s.getRenderShape() == RenderShape.MODEL && f.isEmpty() && plant(s)) return Block.getId(s) | PLANT;
        if (!body && s.getLightEmission() < 10 || s.getRenderShape() == RenderShape.INVISIBLE) return 0;
        BlockState plain = s.getBlock().defaultBlockState();
        return Block.getId(plain.getLightEmission() == s.getLightEmission() ? plain : s) | (ofTheLand(s) ? 0 : BUILT);
    }

    private static boolean plant(BlockState s) {
        Block b = s.getBlock();
        return b instanceof net.minecraft.world.level.block.BushBlock || b instanceof net.minecraft.world.level.block.SugarCaneBlock || b instanceof net.minecraft.world.level.block.CarpetBlock
                || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS);
    }

    private static boolean ofTheLand(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.SAND) || s.is(BlockTags.TERRACOTTA) || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES)
                || s.is(BlockTags.ICE) || s.is(BlockTags.SNOW) || s.is(BlockTags.WART_BLOCKS) || s.is(BlockTags.CORAL_BLOCKS) || s.is(BlockTags.OVERWORLD_CARVER_REPLACEABLES)
                || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.BLACKSTONE) || s.is(Blocks.BASALT) || s.is(Blocks.OBSIDIAN) || s.is(Blocks.CACTUS) || s.is(Blocks.MUSHROOM_STEM)
                || s.is(Blocks.RED_MUSHROOM_BLOCK) || s.is(Blocks.BROWN_MUSHROOM_BLOCK) || s.is(Blocks.MOSS_BLOCK) || s.is(Blocks.BAMBOO);
    }
}
