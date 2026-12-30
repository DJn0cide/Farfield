package com.farfield.mod;

import com.farfield.core.FarTile;
import com.farfield.core.FarView;
import com.farfield.core.RealStore;
import com.farfield.core.RealTile;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Remembers the real chunks of one world (dimension) for the far land. The server's thread only notes which chunk is new or changed; one thread of the lowest priority reads
 * them about once a second and keeps the {@link RealStore}. Kept in the world's folder "farfield" and thrown away when the land is generated in another way.
 */
final class RealLand implements AutoCloseable {
    /** Raise it when the same chunk would be read as something else. */
    private static final int READER = 3;
    private static final int ROUND_MS = 1000;
    private static final Map<ServerLevel, RealLand> ALL = new ConcurrentHashMap<>();

    private final ServerLevel level;
    private final RealStore store;
    private final Consumer<List<FarView.Place>> changed;
    private final ChunkReader reader;
    private final RealTile.Builder builder = new RealTile.Builder();
    private final Thread thread = new Thread(this::work, "Farfield-real");
    private volatile ConcurrentHashMap<Long, LevelChunk> marked = new ConcurrentHashMap<>();
    /** Marked in the round before: by now their light is up to date. */
    private Map<Long, LevelChunk> ripe = Map.of();
    private volatile boolean closed;
    private int failures;
    long chunks, nanos, tiles;                // what the bench asks

    RealLand(ServerLevel level, Land land, Consumer<List<FarView.Place>> changed) throws IOException {
        this.level = level;
        this.changed = changed;
        reader = new ChunkReader(level);
        Path dir = level.getServer().getWorldPath(LevelResource.ROOT).resolve("farfield");
        if (level.dimension() != net.minecraft.world.level.Level.OVERWORLD) dir = dir.resolve(level.dimension().location().toString().replace(':', '/'));
        String about = "reader " + READER + ", store " + RealStore.FORMAT + ", " + land.about();
        Path note = dir.resolve("about.txt");
        Files.createDirectories(dir);
        if (!Files.exists(note) || !Files.readString(note).equals(about)) {
            try (var files = Files.newDirectoryStream(dir, "*.far")) { for (Path p : files) Files.delete(p); }
            Files.deleteIfExists(dir.resolve("blocks.txt"));
            Files.deleteIfExists(dir.resolve("regions.txt"));
            Files.writeString(note, about);
        }
        Names names = new Names(dir.resolve("blocks.txt"));
        store = new RealStore(dir, 8, names::lasting, names::now, reader::solid);
        before = dir.resolve("regions.txt");
        findSaved();
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        ALL.put(level, this);
        thread.start();
    }

    long bytes() throws IOException { return store.bytes(); }
    ServerLevel level() { return level; }

    RealTile get(FarView.Place p) { return store.get(p.level(), p.x(), p.z()); }

    // ---- on the server's thread
    static void chunkLoaded(ServerLevel in, LevelChunk c) { RealLand r = ALL.get(in); if (r != null) r.loaded(c); }
    void loaded(LevelChunk c) { marked.put(c.getPos().toLong(), c); lately = c.getPos(); loadedAt = System.nanoTime(); }
    private volatile long loadedAt = System.nanoTime();
    /** When the last chunk was loaded; the future as long as there are saved ones to read: they count more than anything made ahead. */
    long quietSince() { return reading ? Long.MAX_VALUE / 2 : loadedAt; }
    private volatile boolean reading = true;

    /** A square of 4 x 4 tiles made apart from the world (Ahead.java), its chunks row by row. */
    void ahead(int tx, int tz, ChunkReader.Columns[] chunks) { made.add(new Made(tx, tz, chunks)); }
    private record Made(int tx, int tz, ChunkReader.Columns[] chunks) {}
    private final java.util.concurrent.ConcurrentLinkedQueue<Made> made = new java.util.concurrent.ConcurrentLinkedQueue<>();

    /** Only where nothing is known: what the game itself made or somebody built stays. */
    private void takeMade() {
        for (Made m; !closed && (m = made.poll()) != null; ) {
            List<RealTile> read = new ArrayList<>();
            for (int t = 0; t < 16; t++) {
                int x = t & 3, z = t >> 2;
                RealTile known = store.get(0, m.tx + x, m.tz + z);
                ChunkReader.Columns[] parts = new ChunkReader.Columns[16];
                boolean any = false;
                for (int i = 0; i < 16; i++) {
                    if (known != null && known.has((i >> 2) * 16 * FarTile.N + (i & 3) * 16)) continue;
                    parts[i] = m.chunks[((z * 4 + (i >> 2)) * 16) + x * 4 + (i & 3)];
                    any = true;
                }
                if (any) read.add(tile(parts, m.tx + x, m.tz + z));
            }
            put(read);
        }
    }

    /** The chunks around the spawn are there before any mod is told that the server has started. */
    void loadedBefore() {
        ChunkPos s = new ChunkPos(level.getSharedSpawnPos());
        for (int z = -24; z <= 24; z++) for (int x = -24; x <= 24; x++) {
            LevelChunk c = level.getChunkSource().getChunkNow(s.x + x, s.z + z);
            if (c != null) loaded(c);
        }
    }

    static void blockChanged(ServerLevel in, BlockPos pos) {
        RealLand r = ALL.get(in);
        if (r == null) return;
        long key = ChunkPos.asLong(pos);
        if (r.marked.containsKey(key)) return;
        LevelChunk c = in.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (c != null) r.marked.put(key, c);
    }

    // ---- on its own
    private void work() {
        while (!closed) {
            try { Thread.sleep(region == null && regions.isEmpty() ? ROUND_MS : 20); } catch (InterruptedException e) { return; }
            round();
            saved(System.nanoTime() + ROUND_MS * 1_000_000L);
            reading = region != null || !regions.isEmpty();
            takeMade();
            try { while (!closed && !store.flush(16)) Thread.yield(); } catch (RuntimeException e) { failed(e); }
        }
    }

    private void round() {
        if (System.nanoTime() - lastRound < ROUND_MS * 900_000L) return;
        lastRound = System.nanoTime();
        Map<Long, LevelChunk> now = ripe;
        ripe = marked;
        marked = new ConcurrentHashMap<>();
        take(now);
    }

    // ---- chunks saved before: what was built before Farfield came
    private final Path before;                                                  // names of the region files that were read to the end
    private final List<ChunkPos> regions = new ArrayList<>();
    private Path regionDir;
    private ChunkPos region;
    private int next;
    private volatile ChunkPos lately = new ChunkPos(0, 0);
    private long lastRound;
    long savedChunks, savedNanos, savedInAll;

    private void findSaved() throws IOException {
        regionDir = regions(level);
        var done = new java.util.HashSet<>(Files.exists(before) ? Files.readAllLines(before) : List.<String>of());
        if (!Files.isDirectory(regionDir)) return;
        try (var files = Files.newDirectoryStream(regionDir, "r.*.mca")) {
            for (Path p : files) {
                String[] n = p.getFileName().toString().split("\\.");
                if (n.length == 4 && !done.contains(p.getFileName().toString())) try { regions.add(new ChunkPos(Integer.parseInt(n[1]), Integer.parseInt(n[2]))); } catch (NumberFormatException other) { }
            }
        }
    }

    static Path regions(ServerLevel level) { return DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT)).resolve("region"); }
    private static String name(ChunkPos r) { return "r." + r.x + "." + r.z + ".mca"; }

    /** Reads on, the region nearest to where chunks were last loaded first. */
    private void saved(long until) {
        List<RealTile> read = new ArrayList<>();
        while (!closed && System.nanoTime() < until && (region != null || !regions.isEmpty())) {
            if (region == null) {
                ChunkPos at = lately;
                region = java.util.Collections.min(regions, java.util.Comparator.comparingLong(r -> (long) Math.hypot(r.x * 32 + 16 - at.x, r.z * 32 + 16 - at.z)));
                regions.remove(region);
                next = 0;
            }
            long t0 = System.nanoTime();
            try (var file = new SavedChunks(level, regionDir.resolve(name(region)), region.x, region.z)) {
                for (; next < 64 && !closed && System.nanoTime() < until; next++) {
                    int tx = region.x * 8 + (next & 7), tz = region.z * 8 + (next >> 3);
                    RealTile known = store.get(0, tx, tz);
                    ChunkReader.Columns[] parts = new ChunkReader.Columns[16];
                    boolean any = false;
                    for (int i = 0; i < 16; i++) {
                        if (known != null && known.has((i >> 2) * 16 * FarTile.N + (i & 3) * 16)) continue;       // came from the game itself: newer
                        ChunkReader.Source s = null;
                        try { s = file.read(((next >> 3) * 4 + (i >> 2)) * 32 + (next & 7) * 4 + (i & 3)); } catch (IOException | RuntimeException damaged) { }
                        if (s == null) continue;
                        parts[i] = reader.read(s);
                        savedChunks++;
                        savedInAll++;
                        any = true;
                    }
                    if (any) read.add(tile(parts, tx, tz));
                }
                put(read);
                read.clear();
                if (next == 64) { Files.writeString(before, name(region) + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND); region = null; }
            } catch (IOException | RuntimeException e) { failed(e); region = null; }
            savedNanos += System.nanoTime() - t0;
        }
        if (region == null && regions.isEmpty() && savedChunks > 0) {
            Farfield.LOG.info(String.format("real land: %d saved chunks read, %.2f ms each", savedChunks, savedNanos * 1e-6 / savedChunks));
            savedChunks = 0;
        }
    }

    private void take(Map<Long, LevelChunk> now) {
        if (now.isEmpty()) return;
        long t0 = System.nanoTime();
        Map<Long, List<LevelChunk>> byTile = new HashMap<>();
        for (LevelChunk c : now.values()) byTile.computeIfAbsent(ChunkPos.asLong(c.getPos().x >> 2, c.getPos().z >> 2), k -> new ArrayList<>()).add(c);
        List<RealTile> read = new ArrayList<>();
        for (List<LevelChunk> cs : byTile.values()) {
            try { read.add(tile(cs)); } catch (RuntimeException e) { failed(e); }
            if (read.size() == 16) { put(read); read.clear(); }
        }
        put(read);
        chunks += now.size();
        nanos += System.nanoTime() - t0;
    }

    private void put(List<RealTile> read) {
        if (read.isEmpty()) return;
        try {
            List<FarView.Place> places = store.put(read);
            tiles += places.size();
            if (!places.isEmpty()) changed.accept(places);
        } catch (RuntimeException e) { failed(e); }
    }

    private RealTile tile(List<LevelChunk> of) {
        ChunkReader.Columns[] parts = new ChunkReader.Columns[16];
        ChunkPos any = of.getFirst().getPos();
        for (LevelChunk c : of) parts[(c.getPos().z & 3) * 4 + (c.getPos().x & 3)] = reader.read(c);
        return tile(parts, any.x >> 2, any.z >> 2);
    }

    private RealTile tile(ChunkReader.Columns[] parts, int tx, int tz) {
        builder.begin();
        for (int c = 0; c < FarTile.COLUMNS; c++) {
            int x = c & 63, z = c >> 6;
            ChunkReader.Columns p = parts[(z >> 4) * 4 + (x >> 4)];
            if (p != null) p.give((z & 15) * 16 + (x & 15), c, builder);
        }
        return builder.build(0, tx, tz);
    }

    private void failed(Throwable e) { if (failures++ < 3) Farfield.LOG.error("real chunks could not be kept", e); }

    /** The last changes go in, too. Before the world's chunks are gone. */
    @Override public void close() {
        ALL.remove(level);
        closed = true;
        try { thread.join(20_000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        take(ripe);
        take(marked);
        try {
            store.close();
            Farfield.LOG.info(String.format("real land: %d chunks read, %.2f ms each, %d tiles changed, %d tiles unpacked, %.2f ms each, %.1f MB on disk", chunks, chunks == 0 ? 0 : nanos * 1e-6 / chunks, tiles, store.unpacked(), store.unpackMs(), store.bytes() / 1048576.0));
        } catch (IOException | RuntimeException e) { failed(e); }
    }

    /** Lasting numbers of blocks: the line of their name in a file that only grows. */
    private static final class Names {
        private final Path file;
        private final Map<Integer, Integer> lasting = new HashMap<>();
        private final List<Integer> now = new ArrayList<>();

        Names(Path file) throws IOException {
            this.file = file;
            if (Files.exists(file)) for (String name : Files.readAllLines(file)) {
                int id;
                try { id = Block.getId(BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), name, false).blockState()); }
                catch (com.mojang.brigadier.exceptions.CommandSyntaxException gone) { id = Block.getId(Blocks.STONE.defaultBlockState()); }      // its mod was taken out
                lasting.putIfAbsent(id, now.size());
                now.add(id);
            }
        }

        synchronized int lasting(int id) {
            Integer n = lasting.get(id);
            if (n != null) return n;
            try { Files.writeString(file, BlockStateParser.serialize(Block.stateById(id)) + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND); }
            catch (IOException e) { throw new java.io.UncheckedIOException(e); }
            lasting.put(id, now.size());
            now.add(id);
            return now.size() - 1;
        }

        synchronized int now(int n) {
            if (n >= now.size()) throw new IllegalArgumentException("unknown block " + n);
            return now.get(n);
        }
    }
}
