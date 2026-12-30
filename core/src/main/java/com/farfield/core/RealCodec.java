package com.farfield.core;

import java.util.Arrays;
import java.util.function.IntUnaryOperator;

/**
 * A real tile as bytes, for the disk: about a quarter of what deflate makes of it. Column after column from below to above, every number told by what the columns to the west and north
 * have at the same place ({@link BitCoder}). A few milliseconds a tile, so guessed tiles, kept in memory, stay with {@link TileCodec}. One per thread.
 */
final class RealCodec {
    private static final int N = FarTile.N, COLUMNS = FarTile.COLUMNS, NONE = Integer.MIN_VALUE;
    private static final ThreadLocal<RealCodec> MINE = ThreadLocal.withInitial(RealCodec::new);

    private final BitCoder c = new BitCoder();
    /** The block that came last after these, plus one: a guess that is asked first. */
    private final short[] after = new short[1 << 12];
    private boolean reading;
    // the tile at hand: the one that is packed, or what was unpacked so far
    private int[] start = new int[COLUMNS + 1];
    private short[] bottom = new short[1 << 14], top = new short[1 << 14], block = new short[1 << 14], tint;
    private byte[] built;
    private long[] have;
    private int floor, runs, names;

    /** @param names the number under which a block is kept: the game's own change with its mods */
    static byte[] encode(RealTile t, IntUnaryOperator names) { return new RealCodec(t).pack(t, names); }
    /** Throws IllegalArgumentException for anything that is not such a tile. */
    static RealTile decode(byte[] bytes, int level, int x, int z, IntUnaryOperator blocks) { return MINE.get().unpack(bytes, level, x, z, blocks); }

    private RealCodec() {}
    /** Has the tile's own arrays, so it is not one that unpacks. */
    private RealCodec(RealTile t) {
        start = t.tile.start; bottom = t.tile.bottom; top = t.tile.top; block = t.tile.block; tint = t.tile.tint;
        built = t.built; have = t.have;
    }

    private static int bits(int n) { return 32 - Integer.numberOfLeadingZeros(Math.max(0, n - 1)); }

    private byte[] pack(RealTile t, IntUnaryOperator number) {
        c.write();
        int[] kept = new int[t.tile.palette.length];
        int most = 0;
        for (int i = 0; i < kept.length; i++) most = Math.max(most, kept[i] = number.applyAsInt(t.tile.palette[i]));
        floor = 0;
        for (int i = 0; i < t.tile.runs(); i++) floor = i == 0 ? bottom[0] : Math.min(floor, bottom[i]);
        head(kept, bits(most + 1), t.tile.tints);
        boolean any = false;
        for (byte b : built) any |= b != 0;
        body(t.whole(), any, t.tile.tints.length);
        return c.done();
    }

    private RealTile unpack(byte[] bytes, int level, int x, int z, IntUnaryOperator blocks) {
        reading = true;
        c.read(bytes);
        have = new long[N]; built = new byte[COLUMNS]; tint = new short[COLUMNS];
        int[][] tints = head(null, 0, null);
        body(false, false, tints.length);
        for (int i = 0; i < palette.length; i++) palette[i] = blocks.applyAsInt(palette[i]);
        FarTile t = new FarTile(level, x, z, start.clone(), Arrays.copyOf(bottom, runs), Arrays.copyOf(top, runs), Arrays.copyOf(block, runs), palette, tint, tints);
        return new RealTile(t, have, built);
    }

    private int[] palette;

    private int[][] head(int[] kept, int wide, int[][] tints) {
        int n = c.plain(12, reading ? 0 : kept.length), m = c.plain(13, reading ? 0 : tints.length);
        wide = c.plain(5, wide);
        floor = (short) c.plain(16, floor & 0xFFFF);
        palette = new int[names = n];
        for (int i = 0; i < n; i++) palette[i] = c.plain(wide, reading ? 0 : kept[i]);
        int[][] out = new int[m][3];
        for (int i = 0; i < m; i++) for (int k = 0; k < 3; k++) {
            int v = reading ? 0 : tints[i][k];
            out[i][k] = i > 0 && c.plain(1, v == out[i - 1][k] ? 1 : 0) != 0 ? out[i - 1][k] : c.plain(24, v);
        }
        return out;
    }

    private boolean has(int i) { return (have[i >> 6] >>> (i & 63) & 1) != 0; }

    private void body(boolean whole, boolean anyBuilt, int tints) {
        Arrays.fill(after, (short) 0);
        if (c.plain(1, whole ? 1 : 0) != 0) Arrays.fill(have, -1L);
        else for (int i = 0; i < COLUMNS; i++) {
            int x = i & 63, z = i >> 6, seen = (x > 0 && has(i - 1) ? 1 : 0) | (z > 0 && has(i - N) ? 2 : 0) | (x > 0 && z > 0 && has(i - N - 1) ? 4 : 0) | ((x & 15) == 0 ? 8 : 0) | ((z & 15) == 0 ? 16 : 0);
            c.context(0, 0, seen, 32);
            if (c.bit(1, has(i) ? 1 : 0) != 0) have[z] |= 1L << x;
        }
        anyBuilt = c.plain(1, anyBuilt ? 1 : 0) != 0;
        runs = start[0] = 0;
        for (int i = 0; i < COLUMNS; i++) {
            if (has(i)) {
                int x = i & 63, z = i >> 6, w = x > 0 && has(i - 1) ? i - 1 : -1, n = z > 0 && has(i - N) ? i - N : -1;
                boolean both = w >= 0 && n >= 0;
                if (w < 0) w = n;
                if (n < 0) n = w;
                if (tints > 1) tint(i, w, n, tints);
                column(i, w, n, both && has(i - N - 1), z > 0 && x < 63 && has(i - N + 1));
                if (anyBuilt) built(i, w, n);
            }
            if (reading) start[i + 1] = runs;
            else runs = start[i + 1];
        }
    }

    private void tint(int i, int w, int n, int tints) {
        int v = tint[i] & 0xFFFF, a = w < 0 ? -1 : tint[w] & 0xFFFF, b = n < 0 ? -1 : tint[n] & 0xFFFF;
        c.context(1, 0, BitCoder.hash(a, b, 0, 0), a == b ? 1 : 0);
        if (c.bit(1, v == a ? 1 : 0) != 0) v = a;
        else if (a != b && c.bit(2, v == b ? 1 : 0) != 0) v = b;
        else v = c.name(bits(tints), v);
        if (v < 0 || v >= tints) throw new IllegalArgumentException("tint " + v);
        tint[i] = (short) v;
    }

    private void built(int i, int w, int n) {
        int v = built[i] & 255, a = w < 0 ? 0 : built[w] & 255, b = n < 0 ? 0 : built[n] & 255;
        int end = reading ? runs : start[i + 1];
        c.context(2, 0, BitCoder.hash(end > start[i] ? block[end - 1] : -1, a != 0 ? 1 : 0, b != 0 ? 1 : 0, 0), a << 8 | b);
        if (c.bit(1, v != 0 ? 1 : 0) == 0) v = 0;
        else if (c.bit(2, v == 255 ? 1 : 0) != 0) v = 255;
        else v = c.name(8, v);
        built[i] = (byte) v;
    }

    private int from(int column) { return column < 0 ? 0 : start[column]; }
    private int to(int column) { return column < 0 ? 0 : start[column + 1]; }
    private int block(int i, int end) { return i < end ? block[i] : -1; }

    /** What a column has at height y: its block, -1 for air, -2 above it. */
    private int at(int column, int y) {
        for (int i = start[column], e = start[column + 1]; i < e; i++) if (y < top[i]) return y >= bottom[i] ? block[i] : -1;
        return -2;
    }

    // of the run at hand
    private int wall, sill, under;                 // the west and the north column's run at its height; the block below
    private int second;                            // the one below that

    private void column(int i, int w, int n, boolean corner, boolean other) {
        int s = start[i], e = reading ? 0 : start[i + 1], ws = from(w), we = to(w), ns = from(n), ne = to(n), y = floor;
        wall = ws; sill = ns; under = second = -1;
        for (int k = 0; ; k++) {
            int r = s + k, sub = Math.min(k, 7);
            up(y, we, ne);
            int a = block(wall, we), b = block(sill, ne), wo = open(wall, we, y), no = open(sill, ne, y);
            int nw = corner ? at(i - N - 1, y) : -3, nx = other ? at(i - N + 1, y) : -3;
            int sides = side(nw) * 4 + side(nx);
            int left = Math.clamp(we - ws - k, -1, 3) * 8 + Math.clamp(ne - ns - k, -1, 3);
            int wk = block(ws + k, we), nk = block(ns + k, ne);
            // one answer: 0 a run follows at once, 1 the column ends, else air first
            c.context(3, sub, BitCoder.hash(under, left, wo * 16 + no, 0), BitCoder.hash(under, a * 16 + wo, b * 16 + no, 1), BitCoder.hash(under, second, k, sides), BitCoder.hash(wo * 16 + no, nw, nx, under));
            int gap = c.number(1, r >= e ? 1 : bottom[r] == y ? 0 : bottom[r] - y + 1);
            if (gap == 1) break;
            if (reading) room(r);
            if (gap > 0) gap--;
            if (gap > 0) up(y += gap, we, ne);
            bottom[r] = height(y);
            int id = kind(r, k, y, gap > 0 ? 1 : 0, wk, nk, block(wall, we), block(sill, ne), nw, nx, y - (k == 0 ? y : top[s]));
            if (k == 0) y = ground(i, w, n, corner, other, r);
            else y += thick(r, k, y, gap > 0 ? 1 : 0, id, wk == id ? top[ws + k] - bottom[ws + k] : 0, nk == id ? top[ns + k] - bottom[ns + k] : 0, we, ne, y - top[s]);
            top[r] = height(y);
            second = under;
            under = id;
            if (reading) runs = r + 1;
        }
    }

    private void room(int r) {
        if (r == top.length) {
            if (r >= 1 << 20) throw new IllegalArgumentException("too many runs");
            bottom = Arrays.copyOf(bottom, r * 2); top = Arrays.copyOf(top, r * 2); block = Arrays.copyOf(block, r * 2);
        }
    }

    private static short height(int y) { if (y != (short) y) throw new IllegalArgumentException("height " + y); return (short) y; }
    private static int side(int at) { return at == -3 ? 0 : at == -2 ? 1 : at < 0 ? 2 : 3; }
    /** Blocks of air up to the run, at most 12; 13: there is none. */
    private int open(int i, int end, int y) { return i < end ? Math.clamp(bottom[i] - y, 0, 12) : 13; }
    private void up(int y, int we, int ne) {
        while (wall < we && top[wall] <= y) wall++;
        while (sill < ne && top[sill] <= y) sill++;
    }

    private int kind(int r, int k, int y, int gap, int wk, int nk, int a, int b, int nw, int nx, int high) {
        int place = BitCoder.hash(under, gap, wk, nk) >>> 20, guess = after[place] - 1, id = block[r];
        if (guess < 0) guess = k == 0 || a < 0 ? wk : a;
        c.context(5, Math.min(k, 7), BitCoder.hash(under * 2 + gap, wk, nk, guess), BitCoder.hash(under * 2 + gap, a, b, guess), BitCoder.hash(under * 2 + gap, second, guess, Math.min(high, 20)),
                BitCoder.hash(a, b, nw * 2 + gap, nx, guess));
        if (c.bit(1, id == guess ? 1 : 0) != 0) id = guess;
        else {
            c.context(6, gap, BitCoder.hash(under, gap, 0, 0), BitCoder.hash(a, b, 1, 1), BitCoder.hash(wk, nk, 2, 2), 3);
            id = c.name(bits(names), id);
        }
        if (id < 0 || id >= names) throw new IllegalArgumentException("block " + id);
        after[place] = (short) (id + 1);
        return block[r] = (short) id;
    }

    /** The first run's top follows the slope. */
    private int ground(int i, int w, int n, boolean corner, boolean other, int r) {
        int a = w >= 0 && to(w) > from(w) ? top[from(w)] : NONE, b = n >= 0 && to(n) > from(n) ? top[from(n)] : NONE;
        if (a == NONE) a = b == NONE ? floor : b;
        if (b == NONE) b = a;
        int low = Math.min(a, b), high = Math.max(a, b), q = i - N - 1;
        int guess = corner && to(q) > from(q) ? Math.clamp(a + b - top[from(q)], low, high) : a;
        q = i - N + 1;
        int da = Math.clamp(a - guess, -6, 6), db = Math.clamp(b - guess, -6, 6), dc = other && to(q) > from(q) ? Math.clamp(top[from(q)] - guess, -6, 6) : 9;
        int back = i % N > 1 && has(i - 2) && to(i - 2) > from(i - 2) ? Math.clamp(top[from(i - 2)] - guess, -4, 4) : 9;
        c.context(7, Math.min(15, high - low), BitCoder.hash(da, db, dc, 0), BitCoder.hash(da, db, 1, 1), BitCoder.hash(Math.min(20, high - low), 2, 2, 2), BitCoder.hash(da, db, dc, back));
        return guess + c.signed(top[r] - guess);
    }

    private int thick(int r, int k, int y, int gap, int id, int wt, int nt, int we, int ne, int high) {
        int a = wall < we && bottom[wall] <= y ? Math.min(20, top[wall] - y) + (block[wall] == id ? 0 : 30) : 0, b = sill < ne && bottom[sill] <= y ? Math.min(20, top[sill] - y) + (block[sill] == id ? 0 : 30) : 0;
        wt = Math.min(wt, 20); nt = Math.min(nt, 20);
        c.context(8, Math.min(k, 7), BitCoder.hash(id, wt, nt, 0), BitCoder.hash(id, a, b, 1), BitCoder.hash(id, under, gap, Math.min(high, 20)), BitCoder.hash(id, a * 64 + wt, b * 64 + nt, 3));
        return 1 + c.number(1, top[r] - y - 1);
    }
}
