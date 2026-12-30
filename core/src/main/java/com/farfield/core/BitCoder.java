package com.farfield.core;

import java.util.Arrays;

/**
 * Packs yes and no by how likely each was: several memories ("contexts") say what followed when things looked like this before, weights that learn mix them, and an
 * arithmetic coder spends the fewest bits on what was expected. Whole numbers only, so every machine reads what another wrote. One path for both ways: {@link #bit}
 * takes the bit when packing and gives it when unpacking. Not for several threads.
 */
final class BitCoder {
    private static final int SHIFT = 32 - 17, MIXES = 256 * 16, WAYS = 4, LIMIT = 60;
    /** ln(p / (1 - p)) * 256 of a chance in 4096ths, and back into 65536ths. StrictMath: the same everywhere. */
    private static final short[] STRETCH = new short[4096];
    private static final int[] SQUASH = new int[4096], STEP = new int[LIMIT + 1];
    static {
        for (int i = 0; i < 4096; i++) {
            double p = (i + 0.5) / 4096;
            STRETCH[i] = (short) Math.clamp(StrictMath.round(StrictMath.log(p / (1 - p)) * 256), -2047, 2047);
            SQUASH[i] = (int) Math.clamp(StrictMath.round(65536 / (1 + StrictMath.exp((2048 - i) / 256.0))), 16, 65520);
        }
        for (int i = 0; i <= LIMIT; i++) STEP[i] = 16384 / (2 * i + 3);
    }

    /** A chance of 22 bits, below it how often it was asked. */
    private final int[] odds = new int[1 << 32 - SHIFT], weights = new int[MIXES * WAYS];
    private final int[] at = new int[WAYS], pull = new int[WAYS];
    private int h0, h1, h2, h3, ways, mix;
    private byte[] bytes = new byte[1 << 14];
    private int pos, end, low, high, code;
    private boolean reading;

    private void begin() {
        Arrays.fill(odds, 1 << 31);
        Arrays.fill(weights, 26214);
        low = pos = 0;
        high = -1;
    }

    void write() { begin(); reading = false; }

    void read(byte[] from) {
        begin();
        reading = true;
        bytes = from;
        end = from.length;
        code = 0;
        for (int i = 0; i < 4; i++) code = code << 8 | next();
    }

    private int next() {
        if (pos >= end + 4) throw new IllegalArgumentException("tile ends early");       // the last bytes may be left out: they count as 0
        return pos < end ? bytes[pos++] & 255 : 0 * pos++;
    }

    byte[] done() {
        out(low >>> 24 == high >>> 24 ? low >>> 24 : (low >>> 24) + 1);                  // one byte in between is enough
        return Arrays.copyOf(bytes, pos);
    }

    private void out(int b) {
        if (pos == bytes.length) bytes = Arrays.copyOf(bytes, pos * 2);
        bytes[pos++] = (byte) b;
    }

    // ---- what the next bits look like
    static int hash(int a, int b, int c, int d) { return (((a * 0x2C1B3C6D ^ b) * 0x297A2D39 ^ c) * 0x1B873593 ^ d) * 0xCC9E2D51; }
    static int hash(int a, int b, int c, int d, int e) { return hash(hash(a, b, c, d) >>> 7, e, 1, 2); }

    /** @param kind of question, 0 to 15; sub: 0 to 15, picks the weights */
    void context(int kind, int sub, int a, int b, int c, int d) {
        mix = (kind * 16 + sub) * 16 * WAYS;
        h0 = spread(a, kind * 4); h1 = spread(b, kind * 4 + 1); h2 = spread(c, kind * 4 + 2); h3 = spread(d, kind * 4 + 3);
        ways = 4;
    }
    void context(int kind, int sub, int a, int b) {
        mix = (kind * 16 + sub) * 16 * WAYS;
        h0 = spread(a, kind * 4); h1 = spread(b, kind * 4 + 1);
        ways = 2;
    }
    private static int spread(int h, int which) { h = (h ^ h >>> 15) * 0x85EBCA6B + which * 0x3C6EF372; return h ^ h >>> 13; }

    /** @param node which of the bits that make up one answer */
    int bit(int node, int b) {
        int go = node * 0x9E3779B1, w = mix + Math.min(node, 15) * WAYS;
        int[] odds = this.odds, weights = this.weights;
        int i0 = h0 + go >>> SHIFT, i1 = h1 + go >>> SHIFT, i2 = 0, i3 = 0;
        int s0 = STRETCH[odds[i0] >>> 20], s1 = STRETCH[odds[i1] >>> 20], s2 = 0, s3 = 0;
        long dot = (long) s0 * weights[w] + (long) s1 * weights[w + 1];
        if (ways == 4) {
            i2 = h2 + go >>> SHIFT; i3 = h3 + go >>> SHIFT;
            s2 = STRETCH[odds[i2] >>> 20]; s3 = STRETCH[odds[i3] >>> 20];
            dot += (long) s2 * weights[w + 2] + (long) s3 * weights[w + 3];
        }
        int p = SQUASH[(int) Math.clamp(dot >> 16, -2048, 2047) + 2048];
        b = code(p, b);
        int e = ((b << 16) - p) * 5;                                                     // at most 19 bits, times 12 below
        weights[w] += s0 * e + 0x8000 >> 16; weights[w + 1] += s1 * e + 0x8000 >> 16;
        learn(odds, i0, b); learn(odds, i1, b);
        if (ways == 4) {
            weights[w + 2] += s2 * e + 0x8000 >> 16; weights[w + 3] += s3 * e + 0x8000 >> 16;
            learn(odds, i2, b); learn(odds, i3, b);
        }
        return b;
    }

    private static void learn(int[] odds, int i, int b) {
        int o = odds[i], n = o & 1023, p = o >>> 10;
        int by = ((b != 0 ? 4194303 : 0) - p >> 3) * STEP[n] & ~1023;
        odds[i] = o + by + (n < LIMIT ? 1 : 0);
    }

    private int code(int p, int b) {
        int middle = low + (int) ((high - low & 0xFFFFFFFFL) * p >>> 16);
        if (reading) b = Integer.compareUnsigned(code, middle) <= 0 ? 1 : 0;
        if (b != 0) high = middle; else low = middle + 1;
        while ((low ^ high) >>> 24 == 0) {
            if (reading) code = code << 8 | next(); else out(high >>> 24);
            low <<= 8;
            high = high << 8 | 255;
        }
        return b;
    }

    // ---- numbers
    /** So many bits as they are. */
    int plain(int bits, int v) {
        int r = 0;
        for (int i = bits - 1; i >= 0; i--) r = r << 1 | code(32768, v >>> i & 1);
        return r;
    }

    /** 0 to 2^bits - 1, no order between them. */
    int name(int bits, int v) {
        int n = 1;
        for (int i = bits - 1; i >= 0; i--) n = n << 1 | bit(64 + n, v >>> i & 1);
        return n - (1 << bits);
    }

    /** 0 and up, small ones likely: counted one by one to 12, then by their length. */
    int number(int from, int v) {
        for (int i = 0; i < 12; i++) if (bit(from + i, v > i ? 1 : 0) == 0) return i;
        v -= 11;                                                                          // 1 and up
        int bits = 1;
        while (bit(from + 11 + bits, v >>> bits != 0 ? 1 : 0) != 0) if (++bits > 20) throw new IllegalArgumentException("number too long");
        int r = 1;
        for (int i = bits - 2; i >= 0; i--) r = r << 1 | bit(from + 32 + bits * 12 + i, v >>> i & 1);
        return r + 11;
    }

    int signed(int v) {
        if (bit(1, v != 0 ? 1 : 0) == 0) return 0;
        return bit(2, v > 0 ? 1 : 0) != 0 ? 1 + number(400, v - 1) : -1 - number(800, -v - 1);
    }
}
