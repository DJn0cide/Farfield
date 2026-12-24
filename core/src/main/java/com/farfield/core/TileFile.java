package com.farfield.core;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.BitSet;
import java.util.zip.CRC32;

/**
 * 32 x 32 tiles in one file: a table (where, how long), then the tiles in pieces of 256 bytes. A tile is never written over: the new one goes to a free place,
 * then the table changes, so whatever stops the game half way leaves the old one. Not for several threads.
 */
final class TileFile implements AutoCloseable {
    static final int SIDE = 32;
    private static final int PIECE = 256, TABLE = SIDE * SIDE * 8, FIRST = TABLE / PIECE;

    private final FileChannel file;
    private final int[] at = new int[SIDE * SIDE], length = new int[SIDE * SIDE];
    private final BitSet used = new BitSet();

    TileFile(Path path) throws IOException {
        file = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
        used.set(0, FIRST);
        ByteBuffer t = ByteBuffer.allocate(TABLE);
        read(t, 0);
        t.clear();
        long pieces = (file.size() + PIECE - 1) / PIECE;
        for (int i = 0; i < at.length; i++) {
            int a = t.getInt(), n = t.getInt();
            if (a < FIRST || n < 5 || a + (long) pieces(n) > pieces) continue;      // nothing there, or a table that was damaged
            at[i] = a; length[i] = n;
            used.set(a, a + pieces(n));
        }
    }

    private static int pieces(int bytes) { return (bytes + PIECE - 1) / PIECE; }
    static int index(int x, int z) { return Math.floorMod(z, SIDE) * SIDE + Math.floorMod(x, SIDE); }

    boolean has(int i) { return at[i] != 0; }

    /** Null when there is none, or it is damaged. */
    byte[] read(int i) throws IOException {
        if (at[i] == 0) return null;
        ByteBuffer b = ByteBuffer.allocate(length[i]);
        read(b, (long) at[i] * PIECE);
        if (b.hasRemaining()) return null;
        b.flip();
        int sum = b.getInt();
        byte[] out = new byte[b.remaining()];
        b.get(out);
        return sum(out) == sum ? out : null;
    }

    void write(int i, byte[] tile) throws IOException {
        int n = tile.length + 4, need = pieces(n), from = FIRST;
        for (int end; ; from = used.nextClearBit(end)) {
            from = used.nextClearBit(from);
            end = used.nextSetBit(from);
            if (end < 0 || end - from >= need) break;
        }
        write(ByteBuffer.allocate(n).putInt(sum(tile)).put(tile).flip(), (long) from * PIECE);
        write(ByteBuffer.allocate(8).putInt(from).putInt(n).flip(), i * 8L);
        if (at[i] != 0) used.clear(at[i], at[i] + pieces(length[i]));
        used.set(from, from + need);
        at[i] = from; length[i] = n;
    }

    private void read(ByteBuffer b, long from) throws IOException { while (b.hasRemaining()) { int n = file.read(b, from); if (n < 0) return; from += n; } }
    private void write(ByteBuffer b, long to) throws IOException { while (b.hasRemaining()) to += file.write(b, to); }
    private static int sum(byte[] b) { CRC32 c = new CRC32(); c.update(b); return (int) c.getValue(); }

    long bytes() throws IOException { return file.size(); }
    @Override public void close() throws IOException { file.close(); }
}
