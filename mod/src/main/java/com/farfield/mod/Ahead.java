package com.farfield.mod;

import com.farfield.api.FarWorld;
import com.farfield.core.FarTile;
import com.farfield.core.FarView;
import com.farfield.core.RealTile;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * Makes the real land around the player while the game has nothing better to do (docs/ahead.md): first the view is whole as guessed land, then square after square
 * of real chunks, the nearest first. They are made apart from the world (PrivateChunks) and go where the land of loaded chunks goes, so each is made once.
 */
final class Ahead implements AutoCloseable {
    /** Squares are tiles of level 2: 16 x 16 chunks. */
    private static final int LEVEL = 2, TILES = 1 << LEVEL;
    /** So many squares to every side of the player: 128 chunks. Farther out a column of the picture is four blocks wide, and every chunk takes 100 to 200 bytes of disk. */
    private static final int REACH = 8;
    private static final int THREADS = Math.clamp(Runtime.getRuntime().availableProcessors() / 4, 1, 4);
    /** A tick may take 50 ms. */
    private static final long TICK_NANOS = 20_000_000L;
    /** No chunk was loaded and nobody asked for far land for so long. */
    private static final long QUIET_NANOS = 3_000_000_000L, IDLE_NANOS = 15_000_000_000L;
    /** Of all processor threads: busier than that, no more is begun. */
    private static final double BUSY = 0.7;

    private final ServerLevel level;
    private final FarService service;
    private final RealLand real;
    private final Thread[] threads = new Thread[THREADS];
    private final Set<Long> taken = ConcurrentHashMap.newKeySet(), failed = ConcurrentHashMap.newKeySet();
    /** Squares that are whole: they stay so. */
    private final Set<Long> done = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    private volatile long movedAt = System.nanoTime();
    private volatile int px, pz;
    long squares, nanos;

    Ahead(ServerLevel level, FarService service, RealLand real) {
        this.level = level; this.service = service; this.real = real;
        for (int i = 0; i < THREADS; i++) {
            int me = i;
            threads[i] = new PrivateThread(() -> work(me), "Farfield-ahead-" + i);
            threads[i].setDaemon(true);
            threads[i].setPriority(Thread.MIN_PRIORITY);
            threads[i].start();
        }
    }

    private static double load() {
        return ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os ? os.getCpuLoad() : 0;
    }

    /** One thread as long as the game has time to spare (not with AHEAD_IDLE), all of them when the player has stood still for a while. */
    private boolean calm(int me) {
        long now = System.nanoTime();
        int when = service.ahead;
        return when != FarWorld.AHEAD_OFF && service.idle() && real.quietSince() + QUIET_NANOS < now && level.getServer().getAverageTickTimeNanos() < TICK_NANOS && (me == 0 && when == FarWorld.AHEAD_ALWAYS || movedAt + IDLE_NANOS < now);
    }

    private boolean player() {
        List<ServerPlayer> all = level.players();
        ServerPlayer p;
        try { p = all.isEmpty() ? null : all.getFirst(); } catch (RuntimeException e) { return false; }      // left in this moment
        if (p == null) return false;
        int x = p.getBlockX(), z = p.getBlockZ();
        if (Math.abs(x - px) + Math.abs(z - pz) > 8) { px = x; pz = z; movedAt = System.nanoTime(); }
        return true;
    }

    private void work(int me) {
        PrivateChunks maker = null;
        ChunkReader reader = null;
        BooleanSupplier stop = () -> {
            while (!closed && !calm(me)) if (!pause(100)) return true;       // what is begun waits, it is not thrown away
            return closed;
        };
        while (pause(maker == null ? 1000 : 50)) {
            if (!player() || !calm(me) || load() > BUSY) { if (!pause(500)) return; continue; }
            FarView.Place p = next();
            if (p == null) { if (!pause(1000)) return; continue; }
            long key = key(p.x(), p.z());
            try {
                if (maker == null) { maker = new PrivateChunks(level); reader = new ChunkReader(level); }
                long t0 = System.nanoTime();
                ChunkReader.Source[] made = maker.make(p.x() * PrivateChunks.SIDE, p.z() * PrivateChunks.SIDE, stop);
                if (made == null) return;
                var columns = new ChunkReader.Columns[made.length];
                for (int i = 0; i < made.length; i++) columns[i] = reader.read(made[i]);
                real.ahead(p.x() * TILES, p.z() * TILES, columns);
                done.add(key);
                synchronized (this) { squares++; nanos += System.nanoTime() - t0; }
            } catch (Throwable e) {          // one of the pack's features wants a real world: this square stays guessed land
                failed.add(key);
                if (failed.size() <= 3) Farfield.LOG.warn("real land could not be made ahead at chunk {} {}", p.x() * PrivateChunks.SIDE, p.z() * PrivateChunks.SIDE, e);
                if (failed.size() > 50) { Farfield.LOG.warn("no more real land is made ahead"); return; }
            } finally { taken.remove(key); }
        }
    }

    private static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }

    /** The nearest square that is not whole and nobody is at. */
    private FarView.Place next() {
        int side = PrivateChunks.SIDE * 16, cx = Math.floorDiv(px, side), cz = Math.floorDiv(pz, side);
        synchronized (taken) {
            for (int r = 0; r <= REACH; r++) {
                FarView.Place best = null;
                double nearest = Double.MAX_VALUE;
                for (int z = -r; z <= r; z++) for (int x = -r; x <= r; x += Math.abs(z) == r || r == 0 ? 1 : 2 * r) {
                    double dx = (cx + x + 0.5) * side - px, dz = (cz + z + 0.5) * side - pz, d = dx * dx + dz * dz;
                    long key = key(cx + x, cz + z);
                    if (d >= nearest || done.contains(key) || taken.contains(key) || failed.contains(key)) continue;
                    RealTile t = real.get(new FarView.Place(LEVEL, cx + x, cz + z));
                    if (t != null && t.whole()) { done.add(key); continue; }
                    nearest = d;
                    best = new FarView.Place(LEVEL, cx + x, cz + z);
                }
                if (best != null) { taken.add(key(best.x(), best.z())); return best; }
            }
        }
        return null;
    }

    private boolean pause(int ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { return false; }
        return !closed;
    }

    /** Before the world goes. No interrupt: a thread that reads a building's file would close the mod's jar for the whole game. */
    @Override public void close() {
        closed = true;
        for (Thread t : threads) try { t.join(10_000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        if (squares > 0) Farfield.LOG.info(String.format("real land made ahead: %d squares of %d chunks, %.1f ms a chunk on one thread", squares, PrivateChunks.SIDE * PrivateChunks.SIDE,
                nanos * 1e-6 / squares / (PrivateChunks.SIDE * PrivateChunks.SIDE)));
    }
}
