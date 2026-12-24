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
import java.util.function.IntUnaryOperator;

/**
 * The real land of a world on disk, at every level: 32 x 32 tiles a file, "level.x.z.far". What was used last stays in memory; what changed is written by
 * {@link #flush}, so a place that changes every second does not go to disk every second. Any thread may ask.
 */
public final class RealStore implements AutoCloseable {
    private static final int KEPT = 256, OPEN = 24;
    private static final class Entry { RealTile tile; boolean changed; }

    private final Path dir;
    private final IntUnaryOperator toDisk, fromDisk;
    private final int levels;
    private final LinkedHashMap<FarView.Place, Entry> kept = new LinkedHashMap<>(64, 0.75f, true);
    /** Region (level, x / 32, z / 32) to its file; null: known, but not open. A region that is not in it has no file. */
    private final LinkedHashMap<FarView.Place, TileFile> files = new LinkedHashMap<>(64, 0.75f, true);
    private final RealTile.Builder builder = new RealTile.Builder();
    private boolean closed;
    private long puts;

    /** @param toDisk the lasting number of a block, from its number in this run of the game; fromDisk: back */
    public RealStore(Path dir, int levels, IntUnaryOperator toDisk, IntUnaryOperator fromDisk) throws IOException {
        this.dir = dir; this.levels = levels; this.toDisk = toDisk; this.fromDisk = fromDisk;
        Files.createDirectories(dir);
        try (var all = Files.newDirectoryStream(dir, "*.far")) {
            for (Path p : all) {
                String[] n = p.getFileName().toString().split("\\.");
                if (n.length == 4) try { files.put(new FarView.Place(Integer.parseInt(n[0]), Integer.parseInt(n[1]), Integer.parseInt(n[2])), null); } catch (NumberFormatException other) { }
            }
        }
    }

    /** Null when nothing real is known there. Unpacks outside the lock: many threads ask while a view loads. */
    public RealTile get(int level, int x, int z) {
        FarView.Place p = new FarView.Place(level, x, z);
        while (true) {
            byte[] b;
            long seen;
            synchronized (this) {
                Entry e = kept.get(p);
                if (e != null) return e.tile;
                if (closed) return null;
                seen = puts;
                try {
                    TileFile f = file(p, false);
                    int i = TileFile.index(x, z);
                    b = f == null || !f.has(i) ? null : f.read(i);
                } catch (IOException ex) { throw new UncheckedIOException(ex); }
                if (b == null) return null;
            }
            RealTile t;
            try { t = TileCodec.decodeReal(b, fromDisk); } catch (IllegalArgumentException damaged) { return null; }      // made again from the chunks when they are next loaded
            if (t.tile.level != level || t.tile.x != x || t.tile.z != z) return null;
            synchronized (this) {
                if (seen != puts) continue;            // it may be another by now
                if (!closed) keep(p, t, false);
                return t;
            }
        }
    }

    /** Takes new columns of full detail and brings every coarser level up to date. Returns the places whose land is another now. */
    public synchronized List<FarView.Place> put(Collection<RealTile> now) {
        List<FarView.Place> all = new ArrayList<>();
        puts++;
        var changed = new LinkedHashSet<FarView.Place>();
        for (RealTile t : now) {
            RealTile old = get(0, t.tile.x, t.tile.z), next = RealTile.update(old, t, builder);
            if (next.same(old)) continue;
            FarView.Place p = new FarView.Place(0, t.tile.x, t.tile.z);
            keep(p, next, true);
            changed.add(p);
        }
        for (int l = 0; !changed.isEmpty(); l++) {
            all.addAll(changed);
            if (l + 1 == levels) break;
            var above = new LinkedHashSet<FarView.Place>();
            for (var p : changed) above.add(new FarView.Place(l + 1, p.x() >> 1, p.z() >> 1));
            changed.clear();
            RealTile[] parts = new RealTile[4];
            for (var p : above) {
                for (int i = 0; i < 4; i++) parts[i] = get(l, p.x() * 2 + (i & 1), p.z() * 2 + (i >> 1));
                RealTile next = RealTile.coarser(parts, l + 1, p.x(), p.z(), builder), old = get(l + 1, p.x(), p.z());
                if (old == null ? next.count() == 0 : next.same(old)) continue;
                keep(p, next, true);
                changed.add(p);
            }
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
        if (!e.changed) return;
        try { file(p, true).write(TileFile.index(p.x(), p.z()), TileCodec.encode(e.tile, toDisk)); }
        catch (IOException ex) { throw new UncheckedIOException(ex); }
        e.changed = false;
    }

    /** Writes a part of what changed, so nobody waits long for the store. True when nothing is left. */
    public synchronized boolean flush(int most) {
        if (closed) return true;
        for (var e : kept.entrySet()) if (e.getValue().changed) {
            if (most-- == 0) return false;
            write(e.getKey(), e.getValue());
        }
        return true;
    }

    private TileFile file(FarView.Place p, boolean make) throws IOException {
        FarView.Place r = new FarView.Place(p.level(), Math.floorDiv(p.x(), TileFile.SIDE), Math.floorDiv(p.z(), TileFile.SIDE));
        TileFile f = files.get(r);
        if (f != null || !make && !files.containsKey(r)) return f;
        f = new TileFile(dir.resolve(r.level() + "." + r.x() + "." + r.z() + ".far"));
        files.put(r, f);
        int open = 0;
        for (TileFile o : files.values()) if (o != null) open++;
        if (open > OPEN) for (var e : files.entrySet()) if (e.getValue() != null && e.getValue() != f) { e.getValue().close(); e.setValue(null); break; }
        return f;
    }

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
