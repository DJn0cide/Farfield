package com.farfield.mod;

import com.farfield.api.FarWorld;
import com.farfield.core.FarTile;
import com.farfield.core.FarView;
import com.farfield.core.RealTile;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

/**
 * Far terrain of one world (dimension) run by this game: a list of wanted tiles and a few threads of the lowest priority. No locks: a thread of that
 * priority can be put aside for 50 ms while it holds one, and the frame that asks for tiles would wait for it.
 */
final class FarService implements FarWorld, AutoCloseable {
    /** Three quarters of the real cores, at most 6, at the lowest priority: the game's own threads come first. */
    private static final int SUITS = Math.clamp(Runtime.getRuntime().availableProcessors() * 3 / 8, 1, 6);
    /** The most somebody may ask for: one processor thread stays free. */
    private static final int THREADS = Math.max(SUITS, Math.clamp(Runtime.getRuntime().availableProcessors() - 1, 1, 8));

    /** One request; next counts through quick, then full; nextBuilt through built. complete: places whose land came with everything; open: places that are not finished yet. */
    private record Job(List<FarView.Place> quick, List<FarView.Place> full, List<FarView.Place> built, Ready ready, AtomicInteger next, AtomicInteger nextBuilt, Set<FarView.Place> complete, Set<FarView.Place> open) {
        Job(List<FarView.Place> quick, List<FarView.Place> full, List<FarView.Place> built, Ready ready) {
            this(List.copyOf(quick), List.copyOf(full), List.copyOf(built), ready, new AtomicInteger(), new AtomicInteger(), ConcurrentHashMap.newKeySet(), ConcurrentHashMap.newKeySet());
            open.addAll(full);
            open.addAll(built);
        }
    }

    private final Land land;
    private final Thread[] threads = new Thread[THREADS];
    /** Full tiles being made: one that is asked for again meanwhile is handed over by whoever is at it. */
    private final Set<FarView.Place> started = ConcurrentHashMap.newKeySet();
    private final AtomicInteger failures = new AtomicInteger();
    private volatile Job job = new Job(List.of(), List.of(), List.of(), null);
    /** Threads at structures: always one fewer than there are, so new land has a hand free. */
    private final AtomicInteger building = new AtomicInteger();
    private volatile boolean closed;
    /** So many of the threads work, the others sleep. */
    private volatile int limit = SUITS;
    /** Real chunks, or null: guessed land only. */
    private volatile RealLand real;
    /** Places whose real land is another than what was handed over, in order; the set says which are in the queue. */
    private final ConcurrentLinkedQueue<FarView.Place> changed = new ConcurrentLinkedQueue<>();
    private final Set<FarView.Place> queued = ConcurrentHashMap.newKeySet();
    private final AtomicInteger remade = new AtomicInteger();
    /** Real land changed there while the tile was still being made: laid out again when that is finished. */
    private final Set<FarView.Place> waiting = ConcurrentHashMap.newKeySet();
    private final Guesses guesses = new Guesses();

    /** Whoever was asked last. One draws one world at a time: the others stop. */
    private static volatile FarService asked;

    FarService(Land land) { this.land = land; }

    /** With the first request: most worlds of a game are never looked at. */
    private synchronized void start() {
        if (threads[0] != null || closed) return;
        for (int i = 0; i < THREADS; i++) {
            int me = i;
            threads[i] = new Thread(() -> work(me), "Farfield-" + i);
            threads[i].setDaemon(true);
            threads[i].setPriority(Thread.MIN_PRIORITY);
        }
        for (Thread t : threads) t.start();
    }

    @Override public double planetRadius() { return land.radius(); }
    @Override public double latitude(double z) { return land.latitude(z); }
    @Override public int floor() { return land.floor(); }
    @Override public boolean caves() { return land.caves(); }
    @Override public int plant(int blockState) { return land.plant(blockState); }
    @Override public boolean seasons(double x0, double z0, double step, int across, double y0, double yStep, int high, byte[] out) {
        return !closed && land.seasons(x0, z0, step, across, y0, yStep, high, out);
    }

    @Override public void request(List<FarView.Place> quick, List<FarView.Place> full, List<FarView.Place> built, Ready ready) {
        FarService before = asked;
        if (before != this) {
            asked = this;
            if (before != null) before.job = new Job(List.of(), List.of(), List.of(), null);
            start();
        }
        job = new Job(quick, full, built, ready);
        for (var it = waiting.iterator(); it.hasNext(); ) { FarView.Place p = it.next(); it.remove(); if (queued.add(p)) changed.add(p); }      // the old request finishes nothing any more
        wake();
    }

    @Override public void threads(int count) {
        limit = count <= 0 ? SUITS : Math.min(count, THREADS);
        wake();
    }

    /** What was asked for ({@link Ahead} looks here); before anybody asks nobody looks at far land either. */
    volatile int ahead = AHEAD_ALWAYS;
    @Override public void ahead(int when) { ahead = when; }

    private void wake() { for (Thread t : threads) LockSupport.unpark(t); }        // unpark takes null

    void real(RealLand land) { real = land; }
    int remade() { return remade.get(); }

    /** Somebody looks at this world, and everything they asked for is there. */
    boolean idle() {
        Job j = job;
        return !closed && asked == this && j.ready != null && j.open.isEmpty() && changed.isEmpty() && j.next.get() >= j.quick.size() + j.full.size();
    }

    /** Real land has changed there. */
    void changed(List<FarView.Place> places) {
        for (var p : places) if (queued.add(p)) changed.add(p);
        wake();
    }

    private void work(int me) {
        Land.Maker maker = null;
        FarTile.Builder over = new FarTile.Builder();
        boolean hurry = false;
        while (!closed) {
            if (me >= limit) { LockSupport.park(this); continue; }
            if (maker == null) maker = land.maker();
            Job j = job;
            int land = j.quick.size() + j.full.size(), i = j.next.get() < land ? j.next.getAndIncrement() : land;
            boolean first = i < j.quick.size();
            if (first != hurry) Thread.currentThread().setPriority((hurry = first) ? Thread.NORM_PRIORITY - 1 : Thread.MIN_PRIORITY);      // the game makes its chunks after a teleport, too, and would leave the first look nothing
            if (i < land) { make(maker, over, j, i); continue; }
            FarView.Place c = changed.poll();
            if (c != null) { renew(maker, over, c); continue; }
            boolean more = false;
            if (j.nextBuilt.get() < j.built.size()) {
                more = building.incrementAndGet() <= Math.max(1, limit - 1);
                try { if (more && (i = j.nextBuilt.getAndIncrement()) < j.built.size()) build(maker, over, j, i); } finally { building.decrementAndGet(); }
            }
            if (!more && j == job && !closed) LockSupport.park(this);      // a request in between has left its permit: this returns at once
        }
    }

    /** With the real chunks in it. */
    private FarTile laid(FarTile guess, FarView.Place p, FarTile.Builder b) {
        RealTile r = real(p);
        return r == null ? guess : r.over(guess, b);
    }

    private RealTile real(FarView.Place p) { RealLand l = real; return l == null || p.level() >= FarTile.CAVES ? null : l.get(p); }

    private void renew(Land.Maker maker, FarTile.Builder b, FarView.Place p) {
        queued.remove(p);                              // first: a change from now on counts again
        Job j = job;
        if (j.ready == null || !j.ready.wants(p)) return;
        if (j.open.contains(p)) {
            waiting.add(p);
            if (j == job && j.open.contains(p) || !waiting.remove(p)) return;      // finished in between: then nobody else looks at it
        }
        try {
            RealTile r = real(p);
            if (r == null) return;
            j.ready.tile(r.whole() ? r.tile : r.over(guess(maker, p), b), NEWER);
            remade.incrementAndGet();
        } catch (Throwable e) { if (!closed) failed("renewed", p, e); }
    }

    private FarTile caves(Land.Maker maker, FarView.Place p) {
        Guesses.Guess g = guesses.get(p);
        if (g != null) return g.tile();
        FarTile t = maker.makeCaves(p.level() - FarTile.CAVES, p.x(), p.z());
        guesses.put(t, true);
        return t;
    }

    /** With its structures. */
    private FarTile guess(Land.Maker maker, FarView.Place p) {
        Guesses.Guess g = guesses.get(p);
        if (g != null && g.full()) return g.tile();
        FarTile t = maker.make(p.level(), p.x(), p.z(), true);
        guesses.put(t, true);
        return t;
    }

    /** Nothing more comes for this place in this request. */
    private void finished(Job j, FarView.Place p) {
        j.open.remove(p);
        if (waiting.remove(p)) changed(List.of(p));
    }

    private void make(Land.Maker maker, FarTile.Builder b, Job j, int i) {
        boolean rough = i < j.quick.size();
        FarView.Place p = rough ? j.quick.get(i) : j.full.get(i - j.quick.size());
        if (!rough && (j.complete.contains(p) || !started.add(p))) return;       // came whole at the first look
        FarTile t;
        int stage = ROUGH;
        try {
            RealTile r = real(p);
            Guesses.Guess g;
            if (r != null && r.whole()) { t = r.tile; stage = DONE; }
            else if (p.level() >= FarTile.CAVES) { t = caves(maker, p); stage = DONE; }
            else if ((g = guesses.get(p)) != null) { t = laid(g.tile(), p, b); stage = g.full() ? DONE : LAND; }
            else {
                t = rough ? maker.makeRough(p.level(), p.x(), p.z()) : maker.make(p.level(), p.x(), p.z(), false);
                if (!rough) {
                    boolean full = maker.complete() || p.level() > LAST_WITH_STRUCTURES;
                    stage = maker.complete() ? DONE : LAND;
                    guesses.put(t, full);
                }
                t = laid(t, p, b);
            }
        } catch (Throwable e) {
            if (closed) return;
            failed("made", p, e);
            t = FarTile.empty(p.level(), p.x(), p.z());
            stage = rough ? ROUGH : DONE;
        }
        if (stage == DONE) j.complete.add(p);
        Ready to = job.ready;                          // whoever asks now; nobody after a change of worlds
        if (to != null) try { to.tile(t, stage); } catch (Throwable e) { failed("taken", p, e); }
        if (!rough) started.remove(p);                 // only now: see build
        if (stage == DONE || !rough && p.level() > LAST_WITH_STRUCTURES) finished(j, p);
    }

    private void build(Land.Maker maker, FarTile.Builder b, Job j, int i) {
        FarView.Place p = j.built.get(i);
        if (j.complete.contains(p)) return;
        try {
            Boolean any = maker.structures(p.level(), p.x(), p.z(), () -> job != j || closed);
            if (any == null || job != j) return;                     // asked for again if it is still wanted
            if (!any && !started.contains(p)) { guesses.full(p); j.ready.done(p); }      // else another thread still has its land in hand: "nothing to add" would come before it
            else {
                FarTile t = maker.make(p.level(), p.x(), p.z(), true);
                guesses.put(t, true);
                j.ready.tile(laid(t, p, b), DONE);
            }
        } catch (Throwable e) { if (!closed) failed("built", p, e); }
        finished(j, p);
    }

    private void failed(String what, FarView.Place p, Throwable e) { if (failures.getAndIncrement() < 3) Farfield.LOG.error("far tile {} could not be {}", p, what, e); }

    /** Waits for the threads: the world's generator goes right after. */
    @Override public void close() {
        closed = true;
        wake();
        if (asked == this) asked = null;
        for (Thread t : threads) if (t != null) try { t.join(5000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
    }
}
