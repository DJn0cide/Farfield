package com.farfield.mod;

import com.farfield.api.FarWorld;
import com.farfield.core.FarTile;
import com.farfield.core.FarView;
import com.geoforge.mod.world.GeoChunkGenerator;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

/**
 * Far terrain of a Geoforge world run by this game: a list of wanted tiles and a few threads of the lowest priority. No locks: a thread of that
 * priority can be put aside for 50 ms while it holds one, and the frame that asks for tiles would wait for it.
 */
final class FarService implements FarWorld, AutoCloseable {
    /** Three quarters of the real cores, at most 6, at the lowest priority: the game's own threads come first. */
    private static final int THREADS = Math.clamp(Runtime.getRuntime().availableProcessors() * 3 / 8, 1, 6);

    /** One request; next counts through quick, then through full. */
    private record Job(List<FarView.Place> quick, List<FarView.Place> full, Ready ready, AtomicInteger next) {}

    private final GeoChunkGenerator gen;
    private final Thread[] threads = new Thread[THREADS];
    /** Full tiles being made: one that is asked for again meanwhile is handed over by whoever is at it. */
    private final Set<FarView.Place> started = ConcurrentHashMap.newKeySet();
    private final AtomicInteger failures = new AtomicInteger();
    private volatile Job job = new Job(List.of(), List.of(), null, new AtomicInteger());
    private volatile boolean closed;

    FarService(GeoChunkGenerator gen) {
        this.gen = gen;
        for (int i = 0; i < THREADS; i++) {
            threads[i] = new Thread(this::work, "Farfield-" + i);
            threads[i].setDaemon(true);
            threads[i].setPriority(Thread.MIN_PRIORITY);
        }
        for (Thread t : threads) t.start();
    }

    @Override public double planetRadius() {
        var m = gen.model();
        return m.settings.mapWidth() / m.hScale() / (2 * Math.PI);
    }

    @Override public int floor() { return GeoChunkGenerator.MIN_Y; }

    @Override public void request(List<FarView.Place> quick, List<FarView.Place> full, Ready ready) {
        job = new Job(List.copyOf(quick), List.copyOf(full), ready, new AtomicInteger());
        for (Thread t : threads) LockSupport.unpark(t);
    }

    private void work() {
        TileMaker maker = new TileMaker(gen, false);
        while (!closed) {
            Job j = job;
            int i = j.next.get() < j.quick.size() + j.full.size() ? j.next.getAndIncrement() : Integer.MAX_VALUE;
            boolean rough = i < j.quick.size();
            if (!rough && i - j.quick.size() >= j.full.size()) {
                if (j == job && !closed) LockSupport.park(this);      // a request in between has left its permit: this returns at once
                continue;
            }
            FarView.Place p = rough ? j.quick.get(i) : j.full.get(i - j.quick.size());
            if (!rough && !started.add(p)) continue;
            FarTile t;
            try { t = rough ? maker.makeRough(p.level(), p.x(), p.z()) : maker.make(p.level(), p.x(), p.z()); } catch (Throwable e) {
                if (closed) return;
                if (failures.getAndIncrement() < 3) Farfield.LOG.error("far tile {} could not be made", p, e);
                t = TileMaker.empty(p.level(), p.x(), p.z());
            }
            if (!rough) started.remove(p);
            try { job.ready.tile(t, rough); } catch (Throwable e) { if (failures.getAndIncrement() < 3) Farfield.LOG.error("far tile {} was not taken", p, e); }
        }
    }

    /** Waits for the threads: the world's generator goes right after. */
    @Override public void close() {
        closed = true;
        for (Thread t : threads) LockSupport.unpark(t);
        for (Thread t : threads) try { t.join(5000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
    }
}
