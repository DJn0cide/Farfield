package com.farfield.mod;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * -Dfarfield.ahead="name:x,z;name:x,z": makes the square there on its own (PrivateChunks), looks whether the world noticed, then has the game make the same chunks and
 * compares what far land would show of both. Use places where no chunk was ever made. "@nether", "@end" after a name: there. Then the server stops.
 */
final class AheadCheck {
    private static final long LONGEST_MS = 90_000;

    static void run(MinecraftServer server) {
        try {
            for (String site : System.getProperty("farfield.ahead").split(";")) {
                String[] n = site.split("[:,]");
                ServerLevel level = n[0].endsWith("@nether") ? server.getLevel(net.minecraft.world.level.Level.NETHER) : n[0].endsWith("@end") ? server.getLevel(net.minecraft.world.level.Level.END) : server.overworld();
                check(server, level, n[0], Math.floorDiv(Integer.parseInt(n[1].trim()), 64) * 4, Math.floorDiv(Integer.parseInt(n[2].trim()), 64) * 4);
            }
        } catch (Exception e) { Farfield.LOG.error("AHEAD failed", e); }
        server.halt(false);
    }

    private static void check(MinecraftServer server, ServerLevel level, String site, int cx, int cz) throws Exception {
        int side = PrivateChunks.SIDE, all = side * side;
        server.saveEverything(true, true, true);
        Map<String, String> first = files(level);
        server.saveEverything(true, true, true);
        Map<String, String> before = files(level);
        var always = new java.util.HashSet<String>();          // written again at every save, whatever happened
        before.forEach((k, v) -> { if (!v.equals(first.get(k))) always.add(k); });
        int loaded = level.getChunkSource().getLoadedChunksCount();
        var maker = new PrivateChunks(level);
        ChunkReader.Source[][] made = new ChunkReader.Source[2][];
        double[] ms = new double[2];
        Throwable[] wrong = new Throwable[1];
        Thread t = new PrivateThread(() -> {
            for (int i = 0; i < 2 && wrong[0] == null; i++) {
                long t0 = System.nanoTime();
                try { made[i] = maker.make(cx, cz, () -> false); } catch (Throwable e) { wrong[0] = e; }
                ms[i] = (System.nanoTime() - t0) * 1e-6;
            }
        }, "Farfield-ahead");
        t.start();
        t.join(LONGEST_MS);
        if (t.isAlive()) {          // never wait for ever: this server holds the test queue
            var at = new Throwable("where it is");
            at.setStackTrace(t.getStackTrace());
            Farfield.LOG.error("AHEAD " + site + " takes too long", at);
            Runtime.getRuntime().halt(1);
        }
        if (wrong[0] != null) { Farfield.LOG.error("AHEAD " + site + " failed", wrong[0]); return; }
        server.saveEverything(true, true, true);
        Map<String, String> after = files(level);
        after.entrySet().removeIf(e -> e.getValue().equals(before.get(e.getKey())) || always.contains(e.getKey()));
        Farfield.LOG.info(String.format("AHEAD %s: %d chunks in %.0f ms, again in %.0f ms (%.1f ms each); loaded chunks %d, before %d; files that changed: %s (besides %d that every save writes)", site, all, ms[0], ms[1], ms[1] / all,
                level.getChunkSource().getLoadedChunksCount(), loaded, after.isEmpty() ? "none" : after.keySet(), always.size()));

        long t0 = System.nanoTime();
        LevelChunk[] game = new LevelChunk[all];
        for (int i = 0; i < all; i++) game[i] = level.getChunk(cx + i % side, cz + i / side);
        double gameMs = (System.nanoTime() - t0) * 1e-6;
        var reader = new ChunkReader(level);
        int same = 0, top = 0, again = 0, high = 0, runsA = 0, runsB = 0;
        long off = 0;
        Map<String, Integer> kinds = new HashMap<>();
        StringBuilder where = new StringBuilder();
        int shown = 0;
        for (int i = 0; i < all; i++) {
            ChunkReader.Columns a = reader.read(made[0][i]), a2 = reader.read(made[1][i]), b = reader.read(game[i]);
            for (int c = 0; c < 256; c++) {
                runsA += a.start[c + 1] - a.start[c]; runsB += b.start[c + 1] - b.start[c];
                if (equal(a, a2, c)) again++;
                if (equal(a, b, c)) { same++; top++; continue; }
                int ea = a.start[c + 1] - 1, eb = b.start[c + 1] - 1;
                int ha = ea < a.start[c] ? 0 : a.runs[ea * 3 + 1], hb = eb < b.start[c] ? 0 : b.runs[eb * 3 + 1], ka = ea < a.start[c] ? 0 : a.runs[ea * 3 + 2], kb = eb < b.start[c] ? 0 : b.runs[eb * 3 + 2];
                off += Math.abs(ha - hb);
                if (Math.abs(ha - hb) > 2) high++;
                if (ha == hb && ka == kb) top++;
                else kinds.merge(name(ka) + " for " + name(kb), 1, Integer::sum);
                if (shown < 3 && (ha != hb || ka != kb)) { shown++; where.append(' ').append(game[i].getPos().getMinBlockX() + (c & 15)).append(' ').append(hb).append(' ').append(game[i].getPos().getMinBlockZ() + (c >> 4)).append(" (").append(name(ka)).append(' ').append(ha).append(')'); }
            }
        }
        var most = new TreeMap<Integer, String>(java.util.Comparator.reverseOrder());
        kinds.forEach((k, v) -> most.merge(v, k, (x, y) -> x + ", " + y));
        int columns = all * 256;
        Farfield.LOG.info(String.format("AHEAD %s: game took %.0f ms (all its threads). Of %d columns: highest block the same %.2f%%, everything the same %.2f%%, more than 2 blocks higher or lower %.2f%%, mean %.3f blocks; made twice the same %.2f%%; runs %d, game %d",
                site, gameMs, columns, 100.0 * top / columns, 100.0 * same / columns, 100.0 * high / columns, (double) off / columns, 100.0 * again / columns, runsA, runsB));
        Farfield.LOG.info("AHEAD " + site + ": mostly " + most.entrySet().stream().limit(6).map(e -> e.getKey() + " " + e.getValue()).toList() + "; for example" + where);
    }

    private static String name(int id) { return id == 0 ? "nothing" : Block.stateById(id).getBlock().builtInRegistryHolder().key().location().getPath(); }

    private static boolean equal(ChunkReader.Columns a, ChunkReader.Columns b, int c) {
        return Arrays.equals(a.runs, a.start[c] * 3, a.start[c + 1] * 3, b.runs, b.start[c] * 3, b.start[c + 1] * 3);
    }

    /** What the world has on disk of its chunks, points of interest and beings. */
    private static Map<String, String> files(ServerLevel level) throws Exception {
        Path dir = DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT));
        Map<String, String> out = new HashMap<>();
        for (String s : new String[]{"region", "poi", "entities"}) {
            if (!Files.isDirectory(dir.resolve(s))) continue;
            try (var in = Files.newDirectoryStream(dir.resolve(s))) { for (Path p : in) out.put(s + "/" + p.getFileName(), Files.size(p) + " " + Files.getLastModifiedTime(p)); }
        }
        return out;
    }
    private AheadCheck() {}
}
