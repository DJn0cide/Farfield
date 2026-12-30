package com.farfield.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class RealStoreTest {
    private static final int WATER = 5;
    @TempDir Path dir;
    private final RealTile.Builder b = new RealTile.Builder();

    /** One chunk of a tile: ground at a height, and if tower > 0 a tower of 5 x 5 on its middle. */
    private RealTile chunk(int tx, int tz, int cx, int cz, int ground, int tower) {
        b.begin();
        for (int c = 0; c < 4096; c++) {
            int x = (c & 63) - cx * 16, z = (c >> 6) - cz * 16;
            if (x < 0 || x > 15 || z < 0 || z > 15) continue;
            boolean on = tower > 0 && Math.abs(x - 8) <= 2 && Math.abs(z - 8) <= 2;
            b.runs().tints(c, 0x11, 0x22, 0x33);
            b.runs().run(c, -64, ground, 7);
            if (on) b.runs().run(c, ground, ground + tower, 900);
            b.mark(c, on ? 255 : 0);
        }
        return b.build(0, tx, tz);
    }

    private static int top(FarTile t, int c) { return t.start[c] == t.start[c + 1] ? Integer.MIN_VALUE : t.top[t.start[c + 1] - 1]; }
    private static int highest(FarTile t) { int m = Integer.MIN_VALUE; for (int c = 0; c < 4096; c++) m = Math.max(m, top(t, c)); return m; }
    private RealStore open() throws Exception { return new RealStore(dir, 8, i -> i + 1000, i -> i - 1000, i -> i != WATER); }

    @Test void aTowerIsThereAfterARestartAndFromAfar() throws Exception {
        try (RealStore s = open()) {
            var changed = s.put(List.of(chunk(-3, 5, 1, 2, 70, 0)));
            assertEquals(new FarView.Place(0, -3, 5), changed.get(0));
            assertEquals(new FarView.Place(1, -2, 2), changed.get(1));
            assertTrue(s.put(List.of(chunk(-3, 5, 1, 2, 70, 0))).isEmpty(), "nothing new");
            s.put(List.of(chunk(-3, 5, 1, 2, 70, 40)));
        }
        try (RealStore s = open()) {
            RealTile t = s.get(0, -3, 5);
            assertEquals(256, t.count());
            assertEquals(110, highest(t.tile));
            assertEquals(900, t.tile.palette[1]);
            for (int l = 1; l <= 3; l++) assertEquals(110, highest(s.get(l, -3 >> l, 5 >> l).tile), "level " + l);
            assertNull(s.get(0, -3, 6));
        }
    }

    /** The builder had a tile of many tints before: what is left of it must not get into a tile with gaps, that one could not be read again. */
    @Test void aTileWithGapsCanBeReadAgain() throws Exception {
        b.begin();
        for (int c = 0; c < 4096; c++) { b.runs().tints(c, c, c, c); b.runs().run(c, 0, 1, 7); b.mark(c, 0); }
        b.build(0, 9, 9);
        try (RealStore s = open()) { s.put(List.of(chunk(5, 5, 0, 0, 70, 40))); }
        try (RealStore s = open()) { for (int l = 0; l < 5; l++) assertNotNull(s.get(l, 5 >> l, 5 >> l), "level " + l); }
    }

    @Test void aTowerTakenDownGoesAtEveryLevel() throws Exception {
        try (RealStore s = open()) {
            s.put(List.of(chunk(0, 0, 0, 0, 70, 40)));
            s.put(List.of(chunk(0, 0, 0, 0, 70, 0)));
            for (int l = 0; l < 4; l++) assertEquals(70, highest(s.get(l, 0, 0).tile));
        }
    }

    @Test void onlyRealColumnsReplaceTheGuess() {
        FarTile guess = FarTileTest.hills(4), over = null;
        RealTile r = chunk(-7, 12, 3, 0, 500, 0);
        over = r.over(guess, new FarTile.Builder());
        for (int c = 0; c < 4096; c++) assertEquals(r.has(c) ? 500 : top(guess, c), top(over, c));
    }

    /** Where a world ends nothing is guessed: such a tile has no colours either. */
    @Test void realColumnsLieOverAnEmptyGuess() {
        FarTile t = chunk(0, 0, 0, 0, 70, 0).over(FarTile.empty(0, 0, 0), new FarTile.Builder());
        assertEquals(70, highest(t));
    }

    @Test void columnsOfOtherChunksStay() throws Exception {
        try (RealStore s = open()) {
            s.put(List.of(chunk(0, 0, 0, 0, 70, 0)));
            s.put(List.of(chunk(0, 0, 1, 0, 90, 0)));
            RealTile t = s.get(0, 0, 0);
            assertEquals(512, t.count());
            assertEquals(70, top(t.tile, 3)); assertEquals(90, top(t.tile, 20));
        }
    }

    @Test void manyTilesManyTimes() throws Exception {
        Random r = new Random(5);
        int[] want = new int[40 * 40];
        try (RealStore s = open()) {
            for (int i = 0; i < 1500; i++) {
                int x = r.nextInt(40), z = r.nextInt(40);
                want[z * 40 + x] = 1 + r.nextInt(300);
                s.put(List.of(chunk(x, z, 0, 0, want[z * 40 + x], 0)));
                if (i % 100 == 0) s.flush(10);
            }
        }
        try (RealStore s = open()) {
            for (int i = 0; i < want.length; i++) {
                RealTile t = s.get(0, i % 40, i / 40);
                if (want[i] == 0) assertNull(t); else assertEquals(want[i], top(t.tile, 0));
            }
        }
    }

    @Test void aDamagedFileLosesTilesNotTheGame() throws Exception {
        try (RealStore s = open()) { s.put(List.of(chunk(0, 0, 0, 0, 70, 0), chunk(1, 0, 0, 0, 71, 0))); }
        Path f = dir.resolve("0.0.far");
        Random r = new Random(6);
        byte[] good = Files.readAllBytes(f);
        for (int k = 0; k < 50; k++) {
            byte[] bad = good.clone();
            for (int i = 0; i < 40; i++) bad[r.nextInt(bad.length)] ^= (byte) (1 + r.nextInt(255));
            Files.write(f, k % 5 == 0 ? java.util.Arrays.copyOf(bad, r.nextInt(bad.length)) : bad);
            try (RealStore s = open()) {
                RealTile t = s.get(0, 0, 0);
                if (t != null) assertEquals(70, highest(t.tile));
                s.put(List.of(chunk(0, 0, 0, 0, 72, 0)));
                assertEquals(72, highest(s.get(0, 0, 0).tile));
            }
        }
    }

    /** Any land: caves, overhangs, plants, gaps, water, buildings. */
    private RealTile wild(long seed, int level, int x, int z) {
        Random r = new Random(seed);
        b.begin();
        boolean gaps = r.nextInt(3) == 0;
        int g = r.nextInt(300) - 60, kinds = 1 + r.nextInt(30);
        for (int c = 0; c < 4096; c++) {
            if (gaps && r.nextInt(5) == 0) continue;
            g += r.nextInt(3) - 1;
            int y = -64 + (r.nextInt(50) == 0 ? r.nextInt(9) : 0);
            if (r.nextInt(400) != 0) for (int k = 0, n = 1 + r.nextInt(6); k < n; k++) {
                int to = k == 0 ? Math.max(y + 1, g) : y + 1 + (r.nextInt(30) == 0 ? r.nextInt(3000) : r.nextInt(5));
                b.runs().run(c, y, to, r.nextInt(kinds));
                y = to + (r.nextInt(3) == 0 ? r.nextInt(40) : 0);
            }
            b.runs().tints(c, r.nextInt(4), 5, r.nextInt(2));
            b.mark(c, r.nextInt(9) == 0 ? r.nextInt(256) : 0);
        }
        return b.build(level, x, z);
    }

    @Test void whatIsPackedComesBackTheSame() {
        for (int i = 0; i < 60; i++) {
            RealTile t = wild(i, i % 6, i - 30, 7 * i);
            RealTile u = RealCodec.decode(RealCodec.encode(t, k -> k * 3 + 1), i % 6, i - 30, 7 * i, k -> (k - 1) / 3);
            assertTrue(u.same(t), "tile " + i);
        }
        RealTile none = b.begin().build(0, 0, 0);
        assertTrue(RealCodec.decode(RealCodec.encode(none, k -> k), 0, 0, 0, k -> k).same(none));
    }

    @Test void damagedBytesAreNoTileOrAnotherOne() {
        byte[] good = RealCodec.encode(wild(3, 0, 0, 0), k -> k);
        Random r = new Random(8);
        for (int k = 0; k < 300; k++) {
            byte[] bad = java.util.Arrays.copyOf(good, k % 3 == 0 ? r.nextInt(good.length) : good.length);
            for (int i = 0; i < 5 && bad.length > 0; i++) bad[r.nextInt(bad.length)] ^= (byte) (1 + r.nextInt(255));
            try { RealCodec.decode(bad, 0, 0, 0, n -> n); } catch (IllegalArgumentException expected) { }
        }
    }

    /** What can be seen from any side or from above, block by block. */
    @Test void onlyHiddenBlocksBecomePlain() {
        int gone = 0;
        for (int i = 0; i < 12; i++) {
            RealTile t = wild(100 + i, 0, 0, 0), p = t.plain(k -> k != WATER, new RealTile.Builder());
            for (int c = 0; c < 4096; c++) {
                assertEquals(t.has(c), p.has(c));
                assertEquals(t.built(c), p.built(c));
                for (int y = -64; y < 400; y++) {
                    int a = at(t, c, y), q = at(p, c, y);
                    if (a == q) continue;
                    gone++;
                    int x = c & 63, z = c >> 6;
                    assertTrue(x > 0 && x < 63 && z > 0 && z < 63, "at the edge");
                    for (int n : new int[]{at(t, c - 1, y), at(t, c + 1, y), at(t, c - 64, y), at(t, c + 64, y), at(t, c, y + 1), at(t, c, y - 1), a, q}) assertTrue(n >= 0 && n != WATER, "it was seen");
                }
            }
        }
        assertTrue(gone > 100);
    }

    private static int at(RealTile r, int c, int y) {
        FarTile t = r.tile;
        for (int i = t.start[c]; i < t.start[c + 1]; i++) if (y >= t.bottom[i] && y < t.top[i]) return t.palette[t.block[i]];
        return -1;
    }

    /** Levels that are not on disk are what they were when they were made, and a change is told at every level it reaches. */
    @Test void levelsThatAreNotKeptAreTheSame() throws Exception {
        Random r = new Random(4);
        var tiles = new java.util.HashMap<FarView.Place, RealTile>();
        try (RealStore s = open()) {
            for (int i = 0; i < 40; i++) {
                int x = r.nextInt(12) - 6, z = r.nextInt(12) - 6;
                var before = new java.util.HashMap<FarView.Place, RealTile>();
                for (int l = 0; l < 8; l++) before.put(new FarView.Place(l, x >> l, z >> l), s.get(l, x >> l, z >> l));
                var told = s.put(List.of(wild(i, 0, x, z)));
                for (var e : before.entrySet()) {
                    var p = e.getKey();
                    RealTile now = s.get(p.level(), p.x(), p.z());
                    assertEquals(now != null && !now.same(e.getValue()), told.contains(p), "told of " + p);
                    tiles.put(p, now);
                }
                if (i % 7 == 0) s.flush(5);
            }
        }
        try (RealStore s = open()) { for (var e : tiles.entrySet()) { var p = e.getKey(); RealTile t = s.get(p.level(), p.x(), p.z()); assertTrue(t == null ? e.getValue() == null : t.same(e.getValue()), "level " + p.level()); } }
    }

    /** Written over and over, a file does not grow. */
    @Test void holesAreClosed() throws Exception {
        long once, often;
        try (RealStore s = open()) { for (int i = 0; i < 40; i++) s.put(List.of(wild(i, 0, i, 0))); }
        try (RealStore s = open()) { once = s.bytes(); }
        for (int k = 1; k < 4; k++) try (RealStore s = open()) { for (int i = 0; i < 40; i++) { s.put(List.of(wild(i + 1000 * k, 0, i, 0))); s.flush(99); } }
        for (int i = 0; i < 40; i++) try (RealStore s = open()) { s.put(List.of(wild(i, 0, i, 0))); if (i < 39) i += 9; }
        try (RealStore s = open()) { often = s.bytes(); assertNotNull(s.get(0, 39, 0)); }
        assertTrue(often < once * 1.3 + 65536, once + " then " + often);
    }
}
