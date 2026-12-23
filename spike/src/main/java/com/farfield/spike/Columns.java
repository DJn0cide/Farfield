package com.farfield.spike;

import java.util.stream.IntStream;

/** The view as columns in plain buffers, with the highest block of ever larger squares above them. */
final class Columns {
    final Gpu.Buf slots, tops, heights, columns, runBase, runs, colours;
    final int highest;

    Columns(Gpu g, Scene s) {
        int n = s.tiles.length, wide = 2 * s.half, total = 0;
        int[] base = new int[n], slot = new int[s.levels * wide * wide], column = new int[n * 4096];
        java.util.Arrays.fill(slot, -1);
        for (int i = 0; i < n; i++) { base[i] = total; total += s.tiles[i].run.length; slot[s.tiles[i].level * wide * wide + s.tiles[i].slot] = i; }
        int[] run = new int[total + 1];
        short[] high = new short[n * 5460], top = new short[s.levels * wide * wide * 5 / 4];
        IntStream.range(0, n).parallel().forEach(i -> {
            Scene.Tile t = s.tiles[i];
            System.arraycopy(t.run, 0, run, base[i], t.run.length);
            for (int c = 0; c < 4096; c++) {
                int m = spread(c & 63) | spread(c >> 6) << 1, k = t.start[c], len = t.start[c + 1] - k;
                if (len > 4095) throw new IllegalStateException("column of " + len + " runs");
                column[i * 4096 + m] = k | len << 20;
                high[i * 5460 + m] = (short) (len == 0 ? 0 : t.run[k] & 4095);
            }
            for (int m = 1, from = 0, at = 4096, size = 1024; m < 6; m++, from = at, at += size, size /= 4)
                for (int c = 0; c < size; c++) for (int j = 0; j < 4; j++) high[i * 5460 + at + c] = (short) Math.max(high[i * 5460 + at + c], high[i * 5460 + from + c * 4 + j]);
        });
        int most = 0;
        for (int l = 0; l < s.levels; l++) for (int z = 0; z < wide; z++) for (int x = 0; x < wide; x++) {
            int i = slot[(l * wide + z) * wide + x], h = 0;
            if (i >= 0) for (int j = 0; j < 4; j++) h = Math.max(h, high[i * 5460 + 5456 + j]);
            else if (l > 0) {               // where the finer square lies: its highest
                int fx = 2 * (x + s.origin[l][0] / 64) - s.origin[l - 1][0] / 64, fz = 2 * (z + s.origin[l][1] / 64) - s.origin[l - 1][1] / 64;
                for (int j = 0; j < 4; j++) h = Math.max(h, top[((l - 1) * wide + fz + (j >> 1)) * wide + fx + (j & 1)]);
            }
            top[(l * wide + z) * wide + x] = (short) h;
            int up = s.levels * wide * wide + (l * wide / 2 + z / 2) * wide / 2 + x / 2;
            top[up] = (short) Math.max(top[up], h);
            most = Math.max(most, h);
        }
        highest = most - Scene.DEEP;
        slots = g.ints(slot); tops = g.shorts(top); heights = g.shorts(high); columns = g.ints(column); runBase = g.ints(base); runs = g.ints(run); colours = g.ints(s.colours);
    }

    private static int spread(int v) { v = (v | v << 4) & 0x0F0F; v = (v | v << 2) & 0x3333; return (v | v << 1) & 0x5555; }

    long bytes() { return slots.size() + tops.size() + heights.size() + columns.size() + runBase.size() + runs.size(); }
    void free(Gpu g) { for (var b : new Gpu.Buf[]{slots, tops, heights, columns, runBase, runs, colours}) g.free(b); }
}
