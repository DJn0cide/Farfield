package com.farfield.core;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class FarTileTest {
    static FarTile hills(long seed) {
        Random r = new Random(seed);
        FarTile.Builder b = new FarTile.Builder().begin();
        int h = 80;
        for (int c = 0; c < FarTile.COLUMNS; c++) {
            b.tints(c, r.nextInt(4), 0xABCDEF, 0x3F76E4);
            if (r.nextInt(50) == 0) continue;                      // nothing at all here
            h = Math.max(-60, Math.min(900, h + r.nextInt(7) - 3));
            b.run(c, -64, h - 4, 1); b.run(c, h - 4, h, 70000);
            if (r.nextInt(3) == 0) b.run(c, h + 5, h + 9, 300 + r.nextInt(5));   // a crown over air
        }
        return b.build(3, -7, 12);
    }

    static void same(FarTile a, FarTile b) {
        assertEquals(a.level, b.level); assertEquals(a.x, b.x); assertEquals(a.z, b.z);
        assertArrayEquals(a.start, b.start); assertArrayEquals(a.bottom, b.bottom); assertArrayEquals(a.top, b.top);
        assertArrayEquals(a.block, b.block); assertArrayEquals(a.palette, b.palette); assertArrayEquals(a.tint, b.tint); assertArrayEquals(a.tints, b.tints);
    }

    @Test
    void comesBackTheSame() { for (int i = 0; i < 20; i++) { FarTile t = hills(i); same(t, TileCodec.decode(TileCodec.encode(t))); } }

    @Test
    void anEmptyTileToo() { FarTile t = new FarTile.Builder().begin().build(0, 0, 0); assertEquals(0, t.runs()); same(t, TileCodec.decode(TileCodec.encode(t))); }

    @Test
    void joinsWhatContinues() {
        FarTile.Builder b = new FarTile.Builder().begin();
        b.run(5, 0, 10, 1); b.run(5, 10, 12, 1); b.run(5, 12, 13, 2);
        FarTile t = b.build(0, 0, 0);
        assertEquals(2, t.runs()); assertEquals(12, t.top[0]); assertEquals(0, t.start[5]); assertEquals(2, t.start[6]);
        assertThrows(IllegalArgumentException.class, () -> { b.begin(); b.run(1, 0, 10, 1); b.run(1, 5, 12, 2); });
    }

    @Test
    void damageIsRefusedNotFollowed() {
        byte[] good = TileCodec.encode(hills(1));
        assertThrows(IllegalArgumentException.class, () -> TileCodec.decode(new byte[3]));
        assertThrows(IllegalArgumentException.class, () -> TileCodec.decode(Arrays.copyOf(good, good.length / 2)));
        Random r = new Random(2);
        for (int i = 0; i < 300; i++) {
            byte[] bad = good.clone();
            for (int k = 0; k < 4; k++) bad[r.nextInt(bad.length)] ^= (byte) (1 + r.nextInt(255));
            try { TileCodec.decode(bad); } catch (IllegalArgumentException expected) { }   // any other exception fails the test
        }
    }

    @Test
    void everyBlockBelongsToOneTile() {
        Random r = new Random(3);
        for (int half : new int[]{4, 8}) for (int i = 0; i < 40; i++) {
            FarView v = new FarView(half, 6);
            int px = r.nextInt(200000) - 100000, pz = r.nextInt(200000) - 100000;
            var tiles = v.tiles(px, pz);
            assertEquals(4 * half * half + 5 * 3 * half * half, tiles.size());
            for (int k = 0; k < 200; k++) {
                int span = v.reach() - (FarTile.N << 5), x = px + r.nextInt(2 * span) - span, z = pz + r.nextInt(2 * span) - span, hits = 0;
                for (var t : tiles) { int s = FarTile.N << t.level(); if (Math.floorDiv(x, s) == t.x() && Math.floorDiv(z, s) == t.z()) hits++; }
                assertEquals(1, hits, "block " + x + " " + z + " seen from " + px + " " + pz);
            }
            FarView.Place near = tiles.get(0);
            assertEquals(0, near.level());
        }
    }
}
