package com.farfield.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;

/**
 * The real land of a world on disk: a file "x.z.far" for every 32 x 32 of the finest tiles. Coarser levels follow from the finest; every second one is kept, too ({@link TileFile}), the
 * others are made when somebody asks. What was used last stays in memory; what changed is written by {@link #flush}, so a place that changes every second does not go to disk every second.
 * Any thread may ask.
 */
public final class RealStore implements AutoCloseable {
    /** Raise it when files of before can no longer be read, or {@link BitCoder} or {@link RealCodec} pack in another way. */
    public static final int FORMAT = 2;
    private static final int KEPT = 256, OPEN = 64;
    private static final class Entry { RealTile tile; boolean changed; }

    private final Path dir;
    private final IntUnaryOperator toDisk, fromDisk;
    private final int levels;
    private final LinkedHashMap<FarView.Place, Entry> kept = new LinkedHashMap<>(64, 0.75f, true);
    /** Region to its file; null: known, but not open. A region that is not in it has no file. */
    private final LinkedHashMap<Long, TileFile> files = new LinkedHashMap<>(64, 0.75f, true);
    private static final ThreadLocal<RealTile.Builder> BUILDER = ThreadLocal.withInitial(RealTile.Builder::new);
    private final IntPredicate solid;
    private boolean closed;
    private long puts;
    private final LongAdder unpacked = new LongAdder(), nanos = new LongAdder();

    /**
     * @param toDisk the lasting number of a block, from its number in this run of the game; fromDisk: back
     * @param solid blocks nobody can look through: what they hide on every side is not kept ({@link RealTile#plain})
     */
    public RealStore(Path dir, int levels, IntUnaryOperator toDisk, IntUnaryOperator fromDisk, IntPredicate solid) throws IOException {
        this.solid = solid;
        this.dir = dir; this.levels = levels; this.toDisk = toDisk; this.fromDisk = fromDisk;
        Files.createDirectories(dir);
        try (var all = Files.newDirectoryStream(dir, "*.far")) {
            for (Path p : all) {
                String[] n = p.getFileName().toString().split("\\.");
                if (n.length == 3) try { files.put(key(Integer.parseInt(n[0]), Integer.parseInt(n[1])), null); } catch (NumberFormatException other) { }
            }
        }
    }

    private static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }

    /** Null when nothing real is known there. Unpacks outside the lock: many threads ask while a view loads. */
    public RealTile get(int level, int x, int z) {
        FarView.Place p = new FarView.Place(level, x, z);
        while (true) {
            byte[] b = null;
            long seen;
            synchronized (this) {
                Entry e = kept.get(p);
                if (e != null) return e.tile;
                if (closed) return null;
                seen = puts;
                if (TileFile.keeps(level)) {
                    try {
                        TileFile f = file(p, false);
                        int i = TileFile.index(level, x, z);
                        b = f == null || !f.has(i) ? null : f.read(i);
                    } catch (IOException ex) { throw new UncheckedIOException(ex); }
                    if (b == null) return null;
                }
            }
            RealTile t;
            long t0 = System.nanoTime();
            if (b == null) t = ofFiner(finer(p), p);
            else try { t = RealCodec.decode(b, level, x, z, fromDisk); } catch (IllegalArgumentException damaged) { return null; }      // made again from the chunks when they are next loaded
            if (b != null) { unpacked.increment(); nanos.add(System.nanoTime() - t0); }
            synchronized (this) {
                if (seen != puts) continue;            // it may be another by now
                if (t != null && !closed) keep(p, t, false);
                return t;
            }
        }
    }

    private RealTile[] finer(FarView.Place p) {
        RealTile[] parts = new RealTile[4];
        for (int i = 0; i < 4; i++) parts[i] = get(p.level() - 1, p.x() * 2 + (i & 1), p.z() * 2 + (i >> 1));
        return parts;
    }

    private static RealTile ofFiner(RealTile[] parts, FarView.Place p) {
        if (parts[0] == null && parts[1] == null && parts[2] == null && parts[3] == null) return null;
        RealTile t = RealTile.coarser(parts, p.level(), p.x(), p.z(), BUILDER.get());
        return t.count() == 0 ? null : t;
    }

    /** Takes new columns of full detail and brings every coarser level up to date. Returns the places whose land is another now. */
    public synchronized List<FarView.Place> put(Collection<RealTile> now) {
        List<FarView.Place> all = new ArrayList<>();
        puts++;
        var changed = new LinkedHashMap<FarView.Place, RealTile>();           // with what was there before, or null
        for (RealTile t : now) {
            FarView.Place p = new FarView.Place(0, t.tile.x, t.tile.z);
            RealTile old = get(0, p.x(), p.z()), next = RealTile.update(old, t, BUILDER.get()).plain(solid, BUILDER.get());
            if (next.same(old)) continue;
            keep(p, next, true);
            changed.putIfAbsent(p, old);
        }
        for (int l = 1; !changed.isEmpty(); l++) {
            all.addAll(changed.keySet());
            if (l == levels) break;
            var above = new LinkedHashMap<FarView.Place, RealTile>();
            var places = new LinkedHashSet<FarView.Place>();
            for (var p : changed.keySet()) places.add(new FarView.Place(l, p.x() >> 1, p.z() >> 1));
            for (var p : places) {
                RealTile[] parts = finer(p);
                RealTile next = ofFiner(parts, p), old;
                Entry e = kept.get(p);
                if (e != null) old = e.tile;
                else if (TileFile.keeps(l)) old = get(l, p.x(), p.z());
                else {                                     // what it was made of before
                    for (int i = 0; i < 4; i++) {
                        FarView.Place q = new FarView.Place(l - 1, p.x() * 2 + (i & 1), p.z() * 2 + (i >> 1));
                        if (changed.containsKey(q)) parts[i] = changed.get(q);
                    }
                    old = ofFiner(parts, p);
                }
                if (next == null || next.same(old)) continue;
                keep(p, next, TileFile.keeps(l));
                above.put(p, old);
            }
            changed = above;
        }
        return all;
    }

    private void keep(FarView.Place p, RealTile t, boolean changed) {
        Entry e = kept.computeIfAbsent(p, k -> new Entry());
        e.tile = t;
        e.changed |= changed;
        for (var it = kept.entrySet().iterator(); kept.size() > KEPT && it.hasNext(); ) {
            var oldest = it.next();
            if (oldest.getValue() == e) break;
            write(oldest.getKey(), oldest.getValue());
            it.remove();
        }
    }

    private void write(FarView.Place p, Entry e) {
        if (e.changed) write(p, e, RealCodec.encode(e.tile, toDisk));
    }

    private void write(FarView.Place p, Entry e, byte[] packed) {
        try { file(p, true).write(TileFile.index(p.level(), p.x(), p.z()), packed); }
        catch (IOException ex) { throw new UncheckedIOException(ex); }
        e.changed = false;
    }

    /** Writes a part of what changed. Packs outside the lock, so nobody waits long for the store. True when nothing is left. */
    public boolean flush(int most) {
        record Work(FarView.Place place, RealTile tile) {}
        List<Work> now = new ArrayList<>();
        boolean all = true;
        synchronized (this) {
            if (closed) return true;
            for (var e : kept.entrySet()) if (e.getValue().changed) {
                if (now.size() == most) { all = false; break; }
                now.add(new Work(e.getKey(), e.getValue().tile));
            }
        }
        for (Work w : now) {
            byte[] packed = RealCodec.encode(w.tile, toDisk);
            synchronized (this) {
                Entry e = closed ? null : kept.get(w.place);
                if (e != null && e.changed && e.tile == w.tile) write(w.place, e, packed);       // else it was written or changed again meanwhile
            }
        }
        return all;
    }

    private TileFile file(FarView.Place p, boolean make) throws IOException {
        int x = TileFile.region(p.level(), p.x()), z = TileFile.region(p.level(), p.z());
        long r = key(x, z);
        TileFile f = files.get(r);
        if (f != null || !make && !files.containsKey(r)) return f;
        f = new TileFile(dir.resolve(x + "." + z + ".far"));
        files.put(r, f);
        int open = 0;
        for (TileFile o : files.values()) if (o != null) open++;
        if (open > OPEN) for (var e : files.entrySet()) if (e.getValue() != null && e.getValue() != f) { e.getValue().close(); e.setValue(null); break; }
        return f;
    }

    /** Tiles read from disk, and what unpacking one took, in ms. */
    public long unpacked() { return unpacked.sum(); }
    public double unpackMs() { return nanos.sum() * 1e-6 / Math.max(1, unpacked.sum()); }

    /** What lies on disk, in bytes. */
    public synchronized long bytes() throws IOException {
        long n = 0;
        try (var all = Files.newDirectoryStream(dir, "*.far")) { for (Path p : all) n += Files.size(p); }
        return n;
    }

    @Override public synchronized void close() throws IOException {
        if (closed) return;
        flush(Integer.MAX_VALUE);
        closed = true;
        kept.clear();
        for (TileFile f : files.values()) if (f != null) f.close();
        files.clear();
    }
}
