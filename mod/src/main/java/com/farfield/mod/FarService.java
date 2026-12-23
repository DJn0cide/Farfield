package com.farfield.mod;

import com.farfield.api.FarWorld;
import com.farfield.core.FarTile;
import com.farfield.core.FarView;
import com.geoforge.mod.structure.LodStructures;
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

    /** One request; next counts through quick, then full; nextBuilt through built. complete: places whose land came with everything. */
    private record Job(List<FarView.Place> quick, List<FarView.Place> full, List<FarView.Place> built, Ready ready, AtomicInteger next, AtomicInteger nextBuilt, Set<FarView.Place> complete) {
        Job(List<FarView.Place> quick, List<FarView.Place> full, List<FarView.Place> built, Ready ready) {
            this(List.copyOf(quick), List.copyOf(full), List.copyOf(built), ready, new AtomicInteger(), new AtomicInteger(), ConcurrentHashMap.newKeySet());
        }
    }

    private final GeoChunkGenerator gen;
    private final Thread[] threads = new Thread[THREADS];
    /** Full tiles being made: one that is asked for again meanwhile is handed over by whoever is at it. */
    private final Set<FarView.Place> started = ConcurrentHashMap.newKeySet();
    private final AtomicInteger failures = new AtomicInteger();
    private volatile Job job = new Job(List.of(), List.of(), List.of(), null);
    /** Threads at structures: always one fewer than there are, so new land has a hand free. */
    private final AtomicInteger building = new AtomicInteger();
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

    @Override public void request(List<FarView.Place> quick, List<FarView.Place> full, List<FarView.Place> built, Ready ready) {
        job = new Job(quick, full, built, ready);
        for (Thread t : threads) LockSupport.unpark(t);
    }

    private void work() {
        TileMaker maker = new TileMaker(gen, true);
        while (!closed) {
            Job j = job;
            int land = j.quick.size() + j.full.size(), i = j.next.get() < land ? j.next.getAndIncrement() : land;
            if (i < land) { land(maker, j, i); continue; }
            boolean more = false;
            if (j.nextBuilt.get() < j.built.size()) {
                more = building.incrementAndGet() <= Math.max(1, THREADS - 1);
                try { if (more && (i = j.nextBuilt.getAndIncrement()) < j.built.size()) build(maker, j, i); } finally { building.decrementAndGet(); }
            }
            if (!more && j == job && !closed) LockSupport.park(this);      // a request in between has left its permit: this returns at once
        }
    }

    private void land(TileMaker maker, Job j, int i) {
        boolean rough = i < j.quick.size();
        FarView.Place p = rough ? j.quick.get(i) : j.full.get(i - j.quick.size());
        if (!rough && !started.add(p)) return;
        FarTile t;
        int stage = ROUGH;
        try {
            t = rough ? maker.makeRough(p.level(), p.x(), p.z()) : maker.make(p.level(), p.x(), p.z(), false);
            if (!rough) stage = maker.complete() ? DONE : LAND;
        } catch (Throwable e) {
            if (closed) return;
            failed("made", p, e);
            t = TileMaker.empty(p.level(), p.x(), p.z());
            stage = rough ? ROUGH : DONE;
        }
        if (stage == DONE) j.complete.add(p);
        try { job.ready.tile(t, stage); } catch (Throwable e) { failed("taken", p, e); }
        if (!rough) started.remove(p);                 // only now: see build
    }

    private void build(TileMaker maker, Job j, int i) {
        FarView.Place p = j.built.get(i);
        if (j.complete.contains(p)) return;
        try {
            int size = FarTile.N << p.level(), x = p.x() * size, z = p.z() * size;
            var feet = LodStructures.gather(x, z, x + size, z + size, 1 << p.level(), () -> job != j || closed);
            if (feet == null || job != j) return;                     // asked for again if it is still wanted
            if (feet.isEmpty() && !started.contains(p)) j.ready.done(p);      // else another thread still has its land in hand: "nothing to add" would come before it
            else j.ready.tile(maker.make(p.level(), p.x(), p.z(), true), DONE);
        } catch (Throwable e) { if (!closed) failed("built", p, e); }
    }

    private void failed(String what, FarView.Place p, Throwable e) { if (failures.getAndIncrement() < 3) Farfield.LOG.error("far tile {} could not be {}", p, what, e); }

    /** Waits for the threads: the world's generator goes right after. */
    @Override public void close() {
        closed = true;
        for (Thread t : threads) LockSupport.unpark(t);
        for (Thread t : threads) try { t.join(5000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
    }
}
