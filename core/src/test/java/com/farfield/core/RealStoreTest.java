package com.farfield.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class RealStoreTest {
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
    private RealStore open() throws Exception { return new RealStore(dir, 8, i -> i + 1000, i -> i - 1000); }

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
        Path f = dir.resolve("0.0.0.far");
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
}
