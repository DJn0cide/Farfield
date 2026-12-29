package com.farfield.core;

/**
 * Daylight in a square of chunks that never were in a world: 15 straight down to the first block that takes some of it, from there one less with every block,
 * more through leaves and water, as the game does it (without the game's half blocks). The outermost chunks are only there to shine in: light goes 14 blocks far.
 */
public final class Daylight {
    /** How much light each block of a section takes, y z x; null: it is all air. */
    public interface Blocks { byte[] taken(int cx, int cz, int section); }

    private final int wide, sections, across, height;
    private final byte[][] taken, light;
    private final int[] open;                 // by column: the lowest place that sees the sky straight up
    private int[] queue = new int[1 << 14];
    private int head, count;

    /** tops: by column of the whole square (z, x), the highest block counted from the lowest section, -1 for none. */
    public Daylight(int wide, int sections, int[] tops, Blocks blocks) {
        this.wide = wide; this.sections = sections;
        across = wide * 16; height = sections * 16;
        taken = new byte[wide * wide * sections][];
        light = new byte[taken.length][];
        open = new int[across * across];
        int[] highest = new int[wide * wide];
        for (int c = 0; c < open.length; c++) {
            int k = (c / across >> 4) * wide + (c % across >> 4);
            highest[k] = Math.max(highest[k], Math.min(tops[c], height - 1) + 1);
        }
        for (int cz = 0; cz < wide; cz++) for (int cx = 0; cx < wide; cx++)
            for (int s = 0; s * 16 < highest[cz * wide + cx]; s++) taken[(cz * wide + cx) * sections + s] = blocks.taken(cx, cz, s);
        for (int c = 0; c < open.length; c++) {
            int x = c % across, z = c / across, y = Math.min(tops[c] + 1, height);
            while (y > 0 && taken(x, y - 1, z) == 0) y--;
            open[c] = y;
        }
        for (int z = 0; z < across; z++) for (int x = 0; x < across; x++) {
            int y = open[z * across + x];
            if (y > 0) reach(x, y - 1, z, 15);
            int beside = y;                   // where a neighbour is still covered, light goes in from the side
            if (x > 0) beside = Math.max(beside, open[z * across + x - 1]);
            if (x < across - 1) beside = Math.max(beside, open[z * across + x + 1]);
            if (z > 0) beside = Math.max(beside, open[(z - 1) * across + x]);
            if (z < across - 1) beside = Math.max(beside, open[(z + 1) * across + x]);
            for (int h = y; h < beside; h++) sides(x, h, z, 15);
        }
        while (count > 0) {
            int p = queue[head];
            head = head + 1 & queue.length - 1;
            count--;
            int x = p % across, z = p / across % across, y = p / across / across, l = at(x, y, z);
            if (l <= 1) continue;
            if (y > 0) reach(x, y - 1, z, l);
            if (y < height - 1) reach(x, y + 1, z, l);
            sides(x, y, z, l);
        }
    }

    private void sides(int x, int y, int z, int l) {
        if (x > 0) reach(x - 1, y, z, l);
        if (x < across - 1) reach(x + 1, y, z, l);
        if (z > 0) reach(x, y, z - 1, l);
        if (z < across - 1) reach(x, y, z + 1, l);
    }

    private int section(int x, int y, int z) { return ((z >> 4) * wide + (x >> 4)) * sections + (y >> 4); }
    private static int in(int x, int y, int z) { return ((y & 15) << 4 | z & 15) << 4 | x & 15; }

    private int taken(int x, int y, int z) {
        byte[] t = taken[section(x, y, z)];
        return t == null ? 0 : t[in(x, y, z)];
    }

    public int at(int x, int y, int z) {
        if (y >= open[z * across + x]) return 15;
        byte[] l = light[section(x, y, z)];
        return l == null ? 0 : l[in(x, y, z)];
    }

    /** Light l stands beside this place. */
    private void reach(int x, int y, int z, int l) {
        if (y >= open[z * across + x]) return;
        l -= Math.max(1, taken(x, y, z));
        if (l <= 0) return;
        int s = section(x, y, z), i = in(x, y, z);
        byte[] a = light[s];
        if (a == null) a = light[s] = new byte[4096];
        if (a[i] >= l) return;
        a[i] = (byte) l;
        if (l == 1) return;
        if (count == queue.length) {
            int[] more = new int[queue.length * 2];
            for (int k = 0; k < count; k++) more[k] = queue[head + k & queue.length - 1];
            queue = more;
            head = 0;
        }
        queue[head + count++ & queue.length - 1] = (y * across + z) * across + x;
    }

    /** A section's light as the game keeps it, two places a byte; null: the same everywhere in it, see {@link #even}. */
    public byte[] nibbles(int cx, int cz, int section) {
        if (even(cx, cz, section) >= 0) return null;
        byte[] out = new byte[2048];
        for (int i = 0; i < 4096; i++) out[i >> 1] |= (byte) (at(cx * 16 + (i & 15), section * 16 + (i >> 8), cz * 16 + (i >> 4 & 15)) << (i & 1) * 4);
        return out;
    }

    /** 15 or 0 where a section is all open or all dark, else -1. */
    public int even(int cx, int cz, int section) {
        boolean above = true, below = light[(cz * wide + cx) * sections + section] == null;
        for (int c = 0; c < 256 && (above || below); c++) {
            int o = open[(cz * 16 + (c >> 4)) * across + cx * 16 + (c & 15)];
            above &= o <= section * 16;
            below &= o >= section * 16 + 16;
        }
        return above ? 15 : below ? 0 : -1;
    }
}
