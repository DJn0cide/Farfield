package com.farfield.core;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.function.IntUnaryOperator;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/** A tile as bytes: like things together and heights as differences from the column before, then deflated. About 1 to 2 bytes a column. */
public final class TileCodec {
    private static final byte VERSION = 1;

    private TileCodec() {}

    public static byte[] encode(FarTile t) {
        var o = new ByteArrayOutputStream(FarTile.COLUMNS * 8);
        write(o, t, IntUnaryOperator.identity());
        return pack(o.toByteArray());
    }

    /** @param names the number under which a block is kept: the game's own change with its mods */
    static byte[] encode(RealTile t, IntUnaryOperator names) {
        var o = new ByteArrayOutputStream(FarTile.COLUMNS * 8);
        write(o, t.tile, names);
        for (long l : t.have) for (int i = 0; i < 64; i += 8) o.write((int) (l >>> i));
        o.write(t.built, 0, t.built.length);
        return pack(o.toByteArray());
    }

    private static void write(ByteArrayOutputStream o, FarTile t, IntUnaryOperator names) {
        o.write(VERSION);
        number(o, t.level); signed(o, t.x); signed(o, t.z);
        number(o, t.palette.length);
        for (int p : t.palette) number(o, names.applyAsInt(p));
        number(o, t.tints.length);
        for (int[] v : t.tints) for (int c : v) number(o, c);
        int most = 0;
        for (int c = 0; c < FarTile.COLUMNS; c++) { int n = t.start[c + 1] - t.start[c]; number(o, n); most = Math.max(most, n); }
        for (int k = 0; k < most; k++) {   // all first runs, all second runs...
            int last = 0;
            for (int c = 0; c < FarTile.COLUMNS; c++) { int i = t.start[c] + k; if (i < t.start[c + 1]) { signed(o, t.top[i] - last); last = t.top[i]; } }
            for (int c = 0; c < FarTile.COLUMNS; c++) { int i = t.start[c] + k; if (i < t.start[c + 1]) { if (k == 0) signed(o, t.bottom[i]); else number(o, t.bottom[i] - t.top[i - 1]); } }
            for (int c = 0; c < FarTile.COLUMNS; c++) { int i = t.start[c] + k; if (i < t.start[c + 1]) number(o, t.block[i] & 0xFFFF); }
        }
        for (short v : t.tint) number(o, v & 0xFFFF);
    }

    private static byte[] pack(byte[] raw) {
        Deflater d = new Deflater(Deflater.BEST_SPEED);
        try {
            d.setInput(raw);
            d.finish();
            byte[] out = new byte[raw.length + raw.length / 1000 + 64];
            int n = 0;
            while (!d.finished()) n += d.deflate(out, n, out.length - n);
            return ByteBuffer.allocate(4 + n).putInt(raw.length).put(out, 0, n).array();
        } finally { d.end(); }
    }

    /** Throws IllegalArgumentException for anything that is not a tile of this version. */
    public static FarTile decode(byte[] bytes) {
        try { return read(unpack(bytes), IntUnaryOperator.identity()); }
        catch (java.nio.BufferUnderflowException e) { throw new IllegalArgumentException("tile ends early", e); }
    }

    static RealTile decodeReal(byte[] bytes, IntUnaryOperator blocks) {
        ByteBuffer in = unpack(bytes);
        try {
            FarTile t = read(in, blocks);
            long[] have = new long[FarTile.N];
            for (int j = 0; j < have.length; j++) for (int i = 0; i < 64; i += 8) have[j] |= (in.get() & 255L) << i;
            byte[] built = new byte[FarTile.COLUMNS];
            in.get(built);
            return new RealTile(t, have, built);
        } catch (java.nio.BufferUnderflowException e) { throw new IllegalArgumentException("tile ends early", e); }
    }

    private static FarTile read(ByteBuffer in, IntUnaryOperator blocks) {
        if (in.get() != VERSION) throw new IllegalArgumentException("not a tile of version " + VERSION);
        int level = number(in), x = signed(in), z = signed(in);
        int[] palette = new int[count(number(in), in)];
        for (int i = 0; i < palette.length; i++) palette[i] = blocks.applyAsInt(number(in));
        int[][] tints = new int[count(number(in), in)][3];
        for (int[] v : tints) for (int i = 0; i < 3; i++) v[i] = number(in);
        int[] start = new int[FarTile.COLUMNS + 1];
        int most = 0;
        for (int c = 0; c < FarTile.COLUMNS; c++) { int n = count(number(in), in); start[c + 1] = start[c] + n; most = Math.max(most, n); }
        int runs = count(start[FarTile.COLUMNS], in);
        short[] bottom = new short[runs], top = new short[runs], block = new short[runs];
        for (int k = 0; k < most; k++) {
            int last = 0;
            for (int c = 0; c < FarTile.COLUMNS; c++) { int i = start[c] + k; if (i < start[c + 1]) top[i] = (short) (last += signed(in)); }
            for (int c = 0; c < FarTile.COLUMNS; c++) { int i = start[c] + k; if (i < start[c + 1]) bottom[i] = (short) (k == 0 ? signed(in) : top[i - 1] + number(in)); }
            for (int c = 0; c < FarTile.COLUMNS; c++) { int i = start[c] + k; if (i < start[c + 1]) block[i] = below(number(in), palette.length); }
        }
        short[] tint = new short[FarTile.COLUMNS];
        for (int c = 0; c < tint.length; c++) tint[c] = below(number(in), Math.max(1, tints.length));
        return new FarTile(level, x, z, start, bottom, top, block, palette, tint, tints);
    }

    private static ByteBuffer unpack(byte[] bytes) {
        if (bytes.length < 4) throw new IllegalArgumentException("no tile");
        int size = ByteBuffer.wrap(bytes).getInt();
        if (size < 1 || size > 1 << 24) throw new IllegalArgumentException("tile of " + size + " bytes");
        byte[] raw = new byte[size];
        Inflater i = new Inflater();
        try {
            i.setInput(bytes, 4, bytes.length - 4);
            int n = 0, got;
            while (n < size && (got = i.inflate(raw, n, size - n)) > 0) n += got;
            if (n != size) throw new IllegalArgumentException("tile ends early");
        } catch (DataFormatException e) { throw new IllegalArgumentException("damaged tile", e); } finally { i.end(); }
        return ByteBuffer.wrap(raw);
    }

    /** A count that the bytes left could hold: a damaged tile must not ask for all memory. */
    private static int count(int n, ByteBuffer in) {
        if (n < 0 || n > in.remaining()) throw new IllegalArgumentException("count " + n);
        return n;
    }

    private static short below(int v, int limit) {
        if (v < 0 || v >= limit) throw new IllegalArgumentException("index " + v + " of " + limit);
        return (short) v;
    }

    private static void number(ByteArrayOutputStream o, int v) { while ((v & ~127) != 0) { o.write(v & 127 | 128); v >>>= 7; } o.write(v); }
    private static void signed(ByteArrayOutputStream o, int v) { number(o, v << 1 ^ v >> 31); }
    private static int signed(ByteBuffer in) { int v = number(in); return v >>> 1 ^ -(v & 1); }
    private static int number(ByteBuffer in) {
        int v = 0;
        for (int s = 0; s < 35; s += 7) { byte b = in.get(); v |= (b & 127) << s; if (b >= 0) return v; }
        throw new IllegalArgumentException("number too long");
    }
}
