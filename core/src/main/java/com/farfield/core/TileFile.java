package com.farfield.core;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.BitSet;
import java.util.zip.CRC32;

/**
 * The tiles of 32 x 32 of the finest ones, and the coarser ones over them that are kept: a table (where, how long), then the tiles in pieces of 16 bytes. A tile is never written over:
 * the new one goes to a free place, then the table changes, so whatever stops the game half way leaves the old one. Not for several threads.
 */
final class TileFile implements AutoCloseable {
    /** Finest tiles along a side: one tile of level {@link #TOP}. */
    static final int SIDE = 32, TOP = 5;
    /** Where each level's tiles begin in the table; -1: not kept, made of the next finer one when it is asked for. All of them would take half as much again. */
    private static final int[] BEGIN = {0, -1, 1024, -1, 1024 + 64, 1024 + 64 + 4};
    private static final int TILES = 1024 + 64 + 4 + 1, PIECE = 16, ENTRY = 6, FIRST = (TILES * ENTRY + PIECE - 1) / PIECE;
    /** Holes that are worth writing the file anew. */
    private static final int WASTE = 1 << 16;

    private final Path path;
    private FileChannel file;
    private final int[] at = new int[TILES], length = new int[TILES];
    private final BitSet used = new BitSet();

    static boolean keeps(int level) { return level < BEGIN.length && BEGIN[level] >= 0; }
    /** The file a tile lies in, x or z. */
    static int region(int level, int v) { return level > TOP ? v << level - TOP : v >> TOP - level; }
    static int index(int level, int x, int z) {
        int side = SIDE >> level;
        return BEGIN[level] + (z & side - 1) * side + (x & side - 1);
    }

    TileFile(Path path) throws IOException {
        this.path = path;
        open();
        used.set(0, FIRST);
        ByteBuffer t = ByteBuffer.allocate(TILES * ENTRY);
        read(t, 0);
        t.clear();
        long pieces = (file.size() + PIECE - 1) / PIECE;
        for (int i = 0; i < TILES; i++) {
            int a = three(t), n = three(t);
            if (a < FIRST || n < 5 || a + (long) pieces(n) > pieces) continue;      // nothing there, or a table that was damaged
            at[i] = a; length[i] = n;
            used.set(a, a + pieces(n));
        }
    }

    private void open() throws IOException { file = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE); }
    private static int three(ByteBuffer t) { return (t.get() & 255) << 16 | t.getShort() & 0xFFFF; }
    private static void three(ByteBuffer t, int v) { t.put((byte) (v >> 16)).putShort((short) v); }
    private static int pieces(int bytes) { return (bytes + PIECE - 1) / PIECE; }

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
        if (n >>> 24 != 0 || from + need >>> 24 != 0) throw new IOException(path + " is full");
        write(ByteBuffer.allocate(n).putInt(sum(tile)).put(tile).flip(), (long) from * PIECE);
        ByteBuffer t = ByteBuffer.allocate(ENTRY);
        three(t, from); three(t, n);
        write(t.flip(), (long) i * ENTRY);
        if (at[i] != 0) used.clear(at[i], at[i] + pieces(length[i]));
        used.set(from, from + need);
        at[i] = from; length[i] = n;
    }

    /** Without holes, as another file that then takes this one's place. */
    private void tighten() throws IOException {
        Path next = path.resolveSibling(path.getFileName() + ".new");
        Files.deleteIfExists(next);
        try (TileFile to = new TileFile(next)) {
            for (int i = 0; i < TILES; i++) { byte[] b = read(i); if (b != null) to.write(i, b); }
            to.file.force(true);
        }
        file.close();
        Files.move(next, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private void read(ByteBuffer b, long from) throws IOException { while (b.hasRemaining()) { int n = file.read(b, from); if (n < 0) return; from += n; } }
    private void write(ByteBuffer b, long to) throws IOException { while (b.hasRemaining()) to += file.write(b, to); }
    private static int sum(byte[] b) { CRC32 c = new CRC32(); c.update(b); return (int) c.getValue(); }

    @Override public void close() throws IOException {
        if (!file.isOpen()) return;
        try {
            long waste = file.size() - (long) used.cardinality() * PIECE;
            if (waste > WASTE && waste > file.size() / 16) tighten();
        } finally { file.close(); }
    }
}
