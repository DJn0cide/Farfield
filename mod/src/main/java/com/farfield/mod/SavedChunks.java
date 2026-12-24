package com.farfield.mod;

import com.mojang.serialization.Codec;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.storage.RegionFileVersion;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * The chunks of one region file, read past the game: what was built before Farfield came, or before the store was thrown away. Only looks, never writes; a chunk
 * that is being saved in the same moment, or is of another version of the game, is left out and comes when the game loads it.
 */
final class SavedChunks implements AutoCloseable {
    private final FileChannel file;
    private final ByteBuffer table = ByteBuffer.allocate(4096);
    private final int regionX, regionZ, minY, sections, bits;
    private final Codec<PalettedContainer<BlockState>> blocks;
    private final Codec<PalettedContainerRO<Holder<Biome>>> biomes;

    SavedChunks(ServerLevel level, Path path, int regionX, int regionZ) throws IOException {
        this.regionX = regionX; this.regionZ = regionZ;
        minY = level.getMinBuildHeight(); sections = level.getSectionsCount(); bits = Mth.ceillog2(level.getHeight() + 1);
        blocks = PalettedContainer.codecRW(Block.BLOCK_STATE_REGISTRY, BlockState.CODEC, PalettedContainer.Strategy.SECTION_STATES, Blocks.AIR.defaultBlockState());
        var all = level.registryAccess().registryOrThrow(Registries.BIOME);
        biomes = PalettedContainer.codecRO(all.asHolderIdMap(), all.holderByNameCodec(), PalettedContainer.Strategy.SECTION_BIOMES, all.getHolderOrThrow(Biomes.PLAINS));
        file = FileChannel.open(path, StandardOpenOption.READ);
        file.read(table, 0);
    }

    /** Chunk i (0 to 1023, row by row) of the region, or null. */
    ChunkReader.Source read(int i) throws IOException {
        int where = table.getInt(i * 4);
        if (where == 0) return null;
        ByteBuffer b = ByteBuffer.allocate((where & 255) * 4096);
        file.read(b, (where >>> 8) * 4096L);
        b.flip();
        if (b.remaining() < 5) return null;
        int length = b.getInt() - 1, how = b.get();
        RegionFileVersion packed = RegionFileVersion.fromId(how);
        if (packed == null || length <= 0 || length > b.remaining()) return null;          // also one so large that it has its own file
        CompoundTag t;
        try (var in = new DataInputStream(packed.wrap(new ByteArrayInputStream(b.array(), 5, length)))) { t = NbtIo.read(in, NbtAccounter.unlimitedHeap()); }
        ChunkPos pos = new ChunkPos(regionX * 32 + (i & 31), regionZ * 32 + (i >> 5));
        if (t.getInt("DataVersion") != SharedConstants.getCurrentVersion().getDataVersion().getVersion() || !t.getString("Status").equals("minecraft:full")
                || !t.getBoolean("isLightOn") || t.getInt("xPos") != pos.x || t.getInt("zPos") != pos.z) return null;
        var s = new ChunkReader.Source(pos, minY, sections);
        CompoundTag maps = t.getCompound("Heightmaps");
        int[] trees = new int[256];
        if (!heights(maps, "WORLD_SURFACE", s.surface) || !heights(maps, "OCEAN_FLOOR", s.ground) || !heights(maps, "MOTION_BLOCKING_NO_LEAVES", trees)) return null;
        int highest = minY;
        for (int c = 0; c < 256; c++) { s.ground[c] = Math.min(s.ground[c], trees[c]); highest = Math.max(highest, s.surface[c]); }
        for (Tag e : t.getList("sections", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) e;
            int k = c.getByte("Y") - (minY >> 4);
            if (k < 0 || k >= sections) continue;
            if (c.contains("block_states")) s.blocks[k] = blocks.parse(NbtOps.INSTANCE, c.getCompound("block_states")).getOrThrow(IOException::new);
            if (c.contains("biomes")) s.biomes[k] = biomes.parse(NbtOps.INSTANCE, c.getCompound("biomes")).getOrThrow(IOException::new);
            byte[] light = c.getByteArray("SkyLight");
            if (light.length == 2048) s.light[k] = new DataLayer(light);
        }
        for (int k = 0; k < sections; k++) {
            if (s.biomes[k] == null) return null;
            if (s.light[k] == null) s.even[k] = minY + k * 16 > highest ? 15 : 0;           // the game leaves out what is dark all over, and the open sky
        }
        return s;
    }

    private boolean heights(CompoundTag maps, String name, int[] out) {
        long[] packed = maps.getLongArray(name);
        if (packed.length != (256 + 64 / bits - 1) / (64 / bits)) return false;
        var b = new SimpleBitStorage(bits, 256, packed);
        for (int c = 0; c < 256; c++) out[c] = b.get(c) + minY - 1;
        return true;
    }

    @Override public void close() throws IOException { file.close(); }
}
