package com.farfield.mod;

import com.farfield.core.FarTile;
import com.farfield.core.FarView;
import com.farfield.core.TileCodec;

import java.util.LinkedHashMap;

/**
 * Guessed tiles that were made before, packed (5 to 8 KB each): a tile whose real chunks change is laid out again without asking Geoforge, and a place one comes
 * back to is there at once. What was not used for the longest time goes first.
 */
final class Guesses {
    private static final long MOST = 48L << 20;
    private record Entry(byte[] tile, boolean full) {}
    /** full: the structures are in it, too. */
    record Guess(FarTile tile, boolean full) {}

    private final LinkedHashMap<FarView.Place, Entry> all = new LinkedHashMap<>(2048, 0.75f, true);
    private long bytes;

    void put(FarTile t, boolean full) {
        Entry e = new Entry(TileCodec.encode(t), full);
        synchronized (this) {
            Entry old = all.put(new FarView.Place(t.level, t.x, t.z), e);
            bytes += e.tile.length - (old == null ? 0 : old.tile.length);
            for (var it = all.values().iterator(); bytes > MOST; ) { bytes -= it.next().tile.length; it.remove(); }
        }
    }

    /** The land that is there lacks nothing. */
    synchronized void full(FarView.Place p) { all.computeIfPresent(p, (k, e) -> e.full ? e : new Entry(e.tile, true)); }

    Guess get(FarView.Place p) {
        Entry e;
        synchronized (this) { e = all.get(p); }
        return e == null ? null : new Guess(TileCodec.decode(e.tile), e.full);
    }

    synchronized long bytes() { return bytes; }
    synchronized int size() { return all.size(); }
}
