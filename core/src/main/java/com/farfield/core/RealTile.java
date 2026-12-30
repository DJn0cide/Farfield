package com.farfield.core;

import java.util.function.IntPredicate;

/**
 * Columns read from real chunks: a tile that knows which of its columns are real, laid over a guessed one ({@link #over}). Coarser ones are made of
 * four finer ones, so a place that was seen once is right at every distance.
 */
public final class RealTile {
    static final int N = FarTile.N, COLUMNS = FarTile.COLUMNS;
    /** A build narrower than this share of a column (of 255) is left out of the coarser level: a pillar would stand there as wide as a house. */
    static final int THIN = 255 / 16;

    public final FarTile tile;
    /** Row by row, a bit for each column that is real. The others have no runs. */
    final long[] have;
    /** How much of a column's ground something built covers whose top it shows, 0 to 255. */
    final byte[] built;

    RealTile(FarTile tile, long[] have, byte[] built) { this.tile = tile; this.have = have; this.built = built; }

    public boolean has(int c) { return (have[c >> 6] >>> (c & 63) & 1) != 0; }
    public int built(int c) { return built[c] & 255; }

    public int count() { int n = 0; for (long l : have) n += Long.bitCount(l); return n; }
    public boolean whole() { for (long l : have) if (l != -1L) return false; return true; }

    /** Collects columns in order; those left out are not real. One per thread. */
    public static final class Builder {
        private final FarTile.Builder b = new FarTile.Builder();
        private long[] have;
        private byte[] built;

        public Builder begin() { b.begin(); have = new long[N]; built = new byte[COLUMNS]; return this; }

        /** Column c of this tile is column from of that one. */
        public void copy(int c, RealTile of, int from) { copy(c, of, from, of.built(from)); }

        void copy(int c, RealTile of, int from, int share) {
            column(b, c, of.tile, from);
            mark(c, share);
        }

        /** After its runs and tints were given to {@link #runs}: column c is real. */
        public void mark(int c, int share) { have[c >> 6] |= 1L << (c & 63); built[c] = (byte) share; }
        public FarTile.Builder runs() { return b; }
        public RealTile build(int level, int x, int z) { return new RealTile(b.build(level, x, z), have, built); }
    }

    static void column(FarTile.Builder b, int c, FarTile t, int from) {
        if (t.tints.length > 0) {            // an empty tile has none
            int[] tint = t.tints[t.tint[from] & 0xFFFF];
            b.tints(c, tint[0], tint[1], tint[2]);
        }
        for (int i = t.start[from]; i < t.start[from + 1]; i++) b.run(c, t.bottom[i], t.top[i], t.palette[t.block[i] & 0xFFFF]);
    }

    /** The guessed tile with every real column in place of its own. */
    public FarTile over(FarTile guess, FarTile.Builder b) {
        b.begin();
        for (int c = 0; c < COLUMNS; c++) column(b, c, has(c) ? tile : guess, c);
        return b.build(tile.level, tile.x, tile.z);
    }

    /** One with some columns taken from a newer tile of the same place; the others stay. old may be null. */
    public static RealTile update(RealTile old, RealTile now, Builder b) {
        if (old == null) return now;
        b.begin();
        for (int c = 0; c < COLUMNS; c++) {
            RealTile from = now.has(c) ? now : old;
            if (from.has(c)) b.copy(c, from, c);
        }
        return b.build(now.tile.level, now.tile.x, now.tile.z);
    }

    /** So many blocks under a top may be of another kind than what lies deeper (the reader's skin). */
    private static final int SKIN = 4;

    /**
     * The same to look at, but simpler: blocks near the top of the ground that others hide on every side become what the second block from the top is, so specks of ore and
     * gravel under a meadow take no room. At the tile's edge, where a neighbour is unknown, all stays.
     */
    public RealTile plain(IntPredicate solid, Builder b) {
        FarTile t = tile;
        boolean[] hides = new boolean[t.palette.length];
        for (int i = 0; i < hides.length; i++) hides[i] = solid.test(t.palette[i]);
        b.begin();
        FarTile.Builder to = b.runs();
        for (int c = 0; c < COLUMNS; c++) {
            if (!has(c)) continue;
            int x = c & 63, z = c >> 6, end = t.start[c + 1];
            boolean inside = x > 0 && x < 63 && z > 0 && z < 63 && has(c - 1) && has(c + 1) && has(c - N) && has(c + N);
            if (t.tints.length > 0) { int[] tint = t.tints[t.tint[c] & 0xFFFF]; to.tints(c, tint[0], tint[1], tint[2]); }
            for (int i = t.start[c], j; i < end; i = j + 1) {                   // i to j: blocks without a gap that hide
                boolean hide = hides[t.block[i] & 0xFFFF];
                for (j = i; hide && j + 1 < end && t.bottom[j + 1] == t.top[j] && hides[t.block[j + 1] & 0xFFFF]; ) j++;
                int high = t.top[j], from = Math.max(t.bottom[i] + 1, high - SKIN), second = 0;
                if (!inside || !hide || high - 1 <= from) { for (int k = i; k <= j; k++) to.run(c, t.bottom[k], t.top[k], t.palette[t.block[k] & 0xFFFF]); continue; }
                for (int k = i; k <= j; k++) if (high - 2 >= t.bottom[k] && high - 2 < t.top[k]) second = t.palette[t.block[k] & 0xFFFF];
                for (int k = i; k <= j; k++) {
                    int id = t.palette[t.block[k] & 0xFFFF], y = Math.min(t.top[k], from);
                    to.run(c, t.bottom[k], y, id);
                    for (y = Math.max(t.bottom[k], from); y < t.top[k]; y++)
                        to.run(c, y, y + 1, y < high - 1 && id != second && hides(hides, c - 1, y) && hides(hides, c + 1, y) && hides(hides, c - N, y) && hides(hides, c + N, y) ? second : id);
                }
            }
            b.mark(c, built(c));
        }
        return b.build(t.level, t.x, t.z);
    }

    private boolean hides(boolean[] hides, int c, int y) {
        FarTile t = tile;
        for (int i = t.start[c]; i < t.start[c + 1]; i++) if (y < t.top[i]) return y >= t.bottom[i] && hides[t.block[i] & 0xFFFF];
        return false;
    }

    /**
     * The tile one level coarser. One of 2 x 2 columns stands for all: the far and the near one of the diagonal in turn, so over the levels it stays about
     * in the middle of the wide column, where the guessed land is looked at. But something built that is higher goes first, or a tower would come and go
     * with the distance.
     *
     * @param parts north west, north east, south west, south east; null where nothing is real
     */
    public static RealTile coarser(RealTile[] parts, int level, int x, int z, Builder b) {
        b.begin();
        int middle = (level & 1) * (N + 1);
        for (int c = 0; c < COLUMNS; c++) {
            int cx = c & 63, cz = c >> 6;
            RealTile t = parts[(cz >> 5) * 2 + (cx >> 5)];
            if (t == null) continue;
            int first = (cz & 31) * 2 * N + (cx & 31) * 2, best = first + middle, share = 0;
            for (int j = 0; j < 4; j++) share += t.built(first + (j >> 1) * N + (j & 1));
            share = (share + 3) / 4;
            if (!t.has(best) && share < THIN) continue;
            int top = t.has(best) ? top(t.tile, best) : Integer.MIN_VALUE, ground = best;
            if (share >= THIN) for (int j = 0; j < 4; j++) {
                int q = first + (j >> 1) * N + (j & 1);
                if (t.has(q) && t.built(q) != 0 && top(t.tile, q) > top) { best = q; top = top(t.tile, q); }
            }
            if (t.has(best)) b.copy(c, t, best, best == ground && t.built(best) == 0 ? 0 : share);
        }
        return b.build(level, x, z);
    }

    private static int top(FarTile t, int c) { return t.start[c] == t.start[c + 1] ? Integer.MIN_VALUE : t.top[t.start[c + 1] - 1]; }

    public boolean same(RealTile o) {
        if (o == null || !java.util.Arrays.equals(have, o.have) || !java.util.Arrays.equals(built, o.built)) return false;
        for (int c = 0; c < COLUMNS; c++) if (!sameColumn(c, o)) return false;
        return true;
    }

    /** Do both have the same land in column c? The palettes may be in another order. */
    public boolean sameColumn(int c, RealTile o) {
        if (has(c) != o.has(c) || built[c] != o.built[c]) return false;
        FarTile a = tile, b = o.tile;
        int n = a.start[c + 1] - a.start[c];
        if (n != b.start[c + 1] - b.start[c]) return false;
        for (int i = a.start[c], j = b.start[c], k = 0; k < n; i++, j++, k++)
            if (a.top[i] != b.top[j] || a.bottom[i] != b.bottom[j] || a.palette[a.block[i] & 0xFFFF] != b.palette[b.block[j] & 0xFFFF]) return false;
        return !has(c) || java.util.Arrays.equals(a.tints[a.tint[c] & 0xFFFF], b.tints[b.tint[c] & 0xFFFF]);
    }
}
