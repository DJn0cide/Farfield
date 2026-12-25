package com.farfield.mod;

import com.farfield.core.FarTile;
import com.farfield.core.FarView;
import com.farfield.core.RealTile;
import com.geoforge.mod.world.GeoChunkGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** Debug tool (-Dfarfield.real="x,z;x,z"): real chunks in and out of the store, a tower that has to outlive a restart, time and size. Puts its blocks back. */
final class RealCheck {
    private RealCheck() {}

    static void run(MinecraftServer server) {
        try {
            var level = server.overworld();
            var gen = (GeoChunkGenerator) level.getChunkSource().getGenerator();
            for (String site : System.getProperty("farfield.real").split(";")) {
                String[] at = site.split(",");
                int tx = Math.floorDiv(Integer.parseInt(at[0]), 64), tz = Math.floorDiv(Integer.parseInt(at[1]), 64);
                LevelChunk[] chunks = new LevelChunk[64];
                for (int i = 0; i < 64; i++) chunks[i] = level.getChunk(tx * 4 + (i & 7), tz * 4 + (i >> 3));
                RealLand land = open(server, gen);
                for (LevelChunk c : chunks) land.loaded(c);
                settle(land);
                Farfield.LOG.info(String.format("REAL %s: %d chunks, %.2f ms each with saving, %d bytes for each of all %d chunks on disk (right only in a new store)", site, land.chunks, land.nanos * 1e-6 / land.chunks, land.bytes() / (land.chunks + land.savedInAll), land.chunks + land.savedInAll));
                int off = 0, water = 0, missing = 0, runs = 0, guessed = 0;
                String where = "";
                for (int t = 0; t < 4; t++) {
                    RealTile r = land.get(new FarView.Place(0, tx + (t & 1), tz + (t >> 1)));
                    FarTile guess = new TileMaker(gen, true).make(0, tx + (t & 1), tz + (t >> 1), true);
                    runs += r.tile.runs(); guessed += guess.runs();
                    for (int c = 0; c < FarTile.COLUMNS; c++) {
                        if (!r.has(c)) { missing++; continue; }
                        int x = (tx + (t & 1)) * 64 + (c & 63), z = (tz + (t >> 1)) * 64 + (c >> 6);
                        int[] near = HeightCheck.near(level.getChunk(x >> 4, z >> 4), x & 15, z & 15), far = HeightCheck.far(r.tile, c);
                        if (near[0] != far[0]) { off++; if (where.isEmpty()) where = x + " " + z + ": chunk " + near[0] + ", tile" + HeightCheck.runs(r.tile, c); }
                        if (near[1] != far[1]) water++;
                    }
                }
                Farfield.LOG.info("REAL " + site + ": of 16384 columns " + missing + " missing, ground off in " + off + ", water in " + water + "; " + runs + " runs (guessed land " + guessed + ") " + where);

                server.saveEverything(true, true, true);
                var reader = new ChunkReader(server.overworld());
                int same = 0, other = 0, none = 0;
                String how = "";
                long t0 = System.nanoTime();
                try (var files = new SavedFiles(level)) {
                    for (LevelChunk c : chunks) {
                        var s = files.read(c.getPos());
                        if (s == null) { none++; continue; }
                        ChunkReader.Columns a = reader.read(s), b = new ChunkReader(server.overworld()).read(c);
                        for (int k = 0; k < 256; k++) {
                            boolean eq = java.util.Arrays.equals(a.runs, a.start[k] * 3, a.start[k + 1] * 3, b.runs, b.start[k] * 3, b.start[k + 1] * 3) && a.built[k] == b.built[k]
                                    && java.util.Arrays.equals(a.tints, k * 3, k * 3 + 3, b.tints, k * 3, k * 3 + 3);
                            if (eq) same++; else { other++; if (how.isEmpty()) how = c.getPos() + " column " + k + ": file " + list(a, k) + ", game " + list(b, k); }
                        }
                    }
                }
                Farfield.LOG.info(String.format("REAL %s: from the files: %d columns the same, %d not, %d chunks left out, %.2f ms a chunk with the comparison; %s", site, same, other, none, (System.nanoTime() - t0) * 1e-6 / 64, how));

                // a tower of 7 x 7 x 60 on the middle of the first chunk
                int bx = tx * 64 + 4, bz = tz * 64 + 4, by = level.getChunk(tx * 4, tz * 4).getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, 7, 7) + 1, top = Math.min(by + 60, level.getMaxBuildHeight());
                BlockState[] before = new BlockState[49 * 60];
                var p = new BlockPos.MutableBlockPos();
                BlockChanges.wanted = true;
                for (int y = by, i = 0; y < top; y++) for (int k = 0; k < 49; k++) {
                    before[i++] = level.getBlockState(p.set(bx + k % 7, y, bz + k / 7));
                    level.setBlock(p, Blocks.STONE_BRICKS.defaultBlockState(), 2);
                }
                settle(land);
                say(site + " tower built to " + top, land, tx, tz);
                land.close();
                land = open(server, gen);
                say(site + " after a restart   ", land, tx, tz);
                for (int y = by, i = 0; y < top; y++) for (int k = 0; k < 49; k++) level.setBlock(p.set(bx + k % 7, y, bz + k / 7), before[i++], 2);
                settle(land);
                say(site + " tower taken down  ", land, tx, tz);
                BlockChanges.wanted = false;
                land.close();
            }
        } catch (Exception e) { Farfield.LOG.error("REAL failed", e); }
        server.halt(false);
    }

    private static String list(ChunkReader.Columns c, int k) {
        StringBuilder b = new StringBuilder();
        for (int i = c.start[k]; i < c.start[k + 1]; i++) b.append(' ').append(c.runs[i * 3]).append("..").append(c.runs[i * 3 + 1]).append(' ').append(Block.stateById(c.runs[i * 3 + 2]).getBlock());
        return b.append(" tints ").append(c.tints[k * 3]).append(' ').append(c.tints[k * 3 + 1]).toString();
    }

    private static final class SavedFiles implements AutoCloseable {
        private final net.minecraft.server.level.ServerLevel level;
        private final java.util.Map<Long, SavedChunks> open = new java.util.HashMap<>();
        SavedFiles(net.minecraft.server.level.ServerLevel level) { this.level = level; }
        ChunkReader.Source read(net.minecraft.world.level.ChunkPos p) throws java.io.IOException {
            int rx = p.x >> 5, rz = p.z >> 5;
            SavedChunks f = open.get(net.minecraft.world.level.ChunkPos.asLong(rx, rz));
            if (f == null) open.put(net.minecraft.world.level.ChunkPos.asLong(rx, rz), f = new SavedChunks(level, RealLand.regions(level).resolve("r." + rx + "." + rz + ".mca"), rx, rz));
            return f.read((p.z & 31) * 32 + (p.x & 31));
        }
        @Override public void close() throws java.io.IOException { for (var f : open.values()) f.close(); }
    }

    private static RealLand open(MinecraftServer server, GeoChunkGenerator gen) throws Exception { return new RealLand(server.overworld(), new GeoLand(server.overworld(), gen), places -> {}); }

    /** Two rounds and a bit: marked, ripe, read. */
    private static void settle(RealLand land) throws InterruptedException { Thread.sleep(3500); }

    private static void say(String what, RealLand land, int tx, int tz) {
        StringBuilder b = new StringBuilder("REAL ").append(what).append(": highest stone brick at each level");
        for (int l = 0; l < 8; l++) {
            RealTile r = land.get(new FarView.Place(l, tx >> l, tz >> l));
            int high = Integer.MIN_VALUE;
            if (r != null) for (int i = 0; i < r.tile.runs(); i++) if (Block.stateById(r.tile.palette[r.tile.block[i] & 0xFFFF]).is(Blocks.STONE_BRICKS)) high = Math.max(high, r.tile.top[i]);
            b.append(' ').append(high == Integer.MIN_VALUE ? "-" : high);
        }
        Farfield.LOG.info(b.toString());
    }
}
