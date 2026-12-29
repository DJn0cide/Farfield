package com.farfield.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Random;
import org.junit.jupiter.api.Test;

class DaylightTest {
    private static final int WIDE = 3, SECTIONS = 4, ACROSS = WIDE * 16, HEIGHT = SECTIONS * 16;
    private final byte[] all = new byte[ACROSS * ACROSS * HEIGHT];

    private int i(int x, int y, int z) { return (y * ACROSS + z) * ACROSS + x; }
    private void fill(int x0, int x1, int y0, int y1, int z0, int z1, int taken) {
        for (int y = y0; y < y1; y++) for (int z = z0; z < z1; z++) for (int x = x0; x < x1; x++) all[i(x, y, z)] = (byte) taken;
    }

    private Daylight light() {
        int[] tops = new int[ACROSS * ACROSS];
        for (int z = 0; z < ACROSS; z++) for (int x = 0; x < ACROSS; x++) {
            int y = HEIGHT - 1;
            while (y >= 0 && all[i(x, y, z)] == 0) y--;
            tops[z * ACROSS + x] = y;
        }
        return new Daylight(WIDE, SECTIONS, tops, (cx, cz, s) -> {
            byte[] out = new byte[4096];
            boolean any = false;
            for (int k = 0; k < 4096; k++) any |= (out[k] = all[i(cx * 16 + (k & 15), s * 16 + (k >> 8), cz * 16 + (k >> 4 & 15))]) != 0;
            return any ? out : null;
        });
    }

    @Test
    void lightGoesUnderARoofOneLessWithEveryBlock() {
        fill(0, ACROSS, 0, 10, 0, ACROSS, 15);
        fill(16, ACROSS, 20, 21, 0, ACROSS, 15);          // a roof over the right side
        Daylight d = light();
        assertEquals(15, d.at(15, 10, 24));
        for (int k = 1; k < 15; k++) assertEquals(15 - k, d.at(15 + k, 12, 24));
        assertEquals(0, d.at(31, 12, 24));
        assertEquals(0, d.at(8, 9, 24));                  // in the ground
        assertEquals(15, d.even(0, 0, 3));
        assertEquals(0, d.even(2, 1, 0));
        assertNull(d.nibbles(0, 0, 3));
    }

    @Test
    void leavesAndWaterTakeALittle() {
        fill(0, ACROSS, 0, 10, 0, ACROSS, 15);
        fill(0, ACROSS, 10, 20, 0, ACROSS, 1);
        Daylight d = light();
        assertEquals(15, d.at(5, 20, 5));
        assertEquals(14, d.at(5, 19, 5));
        assertEquals(5, d.at(5, 10, 5));
    }

    /** Against the plain rule, repeated until nothing changes. */
    @Test
    void asThePlainRuleHasIt() {
        Random r = new Random(5);
        fill(0, ACROSS, 0, 30, 0, ACROSS, 15);
        for (int k = 0; k < 60; k++) {
            int x = r.nextInt(ACROSS - 8), y = r.nextInt(40), z = r.nextInt(ACROSS - 8);
            fill(x, x + 1 + r.nextInt(8), y, y + 1 + r.nextInt(12), z, z + 1 + r.nextInt(8), r.nextInt(3) == 0 ? 15 : r.nextInt(2));
        }
        int[] l = new int[all.length];
        for (int z = 0; z < ACROSS; z++) for (int x = 0; x < ACROSS; x++) for (int y = HEIGHT - 1; y >= 0 && all[i(x, y, z)] == 0; y--) l[i(x, y, z)] = 15;
        for (boolean more = true; more; ) {
            more = false;
            for (int y = 0; y < HEIGHT; y++) for (int z = 0; z < ACROSS; z++) for (int x = 0; x < ACROSS; x++) {
                int best = y == HEIGHT - 1 ? 15 : l[i(x, y + 1, z)];
                if (y > 0) best = Math.max(best, l[i(x, y - 1, z)]);
                if (x > 0) best = Math.max(best, l[i(x - 1, y, z)]);
                if (x < ACROSS - 1) best = Math.max(best, l[i(x + 1, y, z)]);
                if (z > 0) best = Math.max(best, l[i(x, y, z - 1)]);
                if (z < ACROSS - 1) best = Math.max(best, l[i(x, y, z + 1)]);
                best -= Math.max(1, all[i(x, y, z)]);
                if (best > l[i(x, y, z)]) { l[i(x, y, z)] = best; more = true; }
            }
        }
        Daylight d = light();
        for (int y = 0; y < HEIGHT; y++) for (int z = 0; z < ACROSS; z++) for (int x = 0; x < ACROSS; x++) assertEquals(l[i(x, y, z)], d.at(x, y, z), x + " " + y + " " + z);
        for (int c = 0; c < 9; c++) for (int s = 0; s < SECTIONS; s++) {
            byte[] n = d.nibbles(c % 3, c / 3, s);
            int even = d.even(c % 3, c / 3, s);
            for (int k = 0; k < 4096; k++)
                assertEquals(l[i(c % 3 * 16 + (k & 15), s * 16 + (k >> 8), c / 3 * 16 + (k >> 4 & 15))], n == null ? even : n[k >> 1] >> (k & 1) * 4 & 15);
        }
    }
}
