package com.farfield.mod;

import com.farfield.core.FarTile;
import com.farfield.core.FarView;
import com.farfield.core.TileCodec;
import com.geoforge.core.model.ColumnSampler;
import com.geoforge.mod.compat.dh.LodColumns;
import com.geoforge.mod.world.GeoChunkGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;

/** Debug tool (-Dfarfield.capture): writes whole views as files for the drawing tests outside the game (spike/), then stops the server. */
final class Capture {
    private static final FarView VIEW = new FarView(8, 8);

    private Capture() {}

    static void run(MinecraftServer server) {
        try {
            if (!(server.overworld().getChunkSource().getGenerator() instanceof GeoChunkGenerator gen)) throw new IllegalStateException("not a Geoforge world");
            for (String site : System.getProperty("farfield.capture").split(";")) {
                String[] nameAt = site.split(":");
                int[] at = nameAt[1].equals("mountain") ? mountain(gen) : new int[]{Integer.parseInt(nameAt[1].split(",")[0]), Integer.parseInt(nameAt[1].split(",")[1])};
                write(gen, nameAt[0], at[0], at[1]);
            }
        } catch (Exception e) { Farfield.LOG.error("CAPTURE failed", e); }
        server.halt(false);
    }

    /** A valley with the highest land around it, of those within 60,000 blocks. */
    private static int[] mountain(GeoChunkGenerator gen) {
        ColumnSampler cs = sampler(gen);
        int[] best = {0, 0};
        int most = 0;
        for (int z = -60; z < 60; z += 4) for (int x = -60; x < 60; x += 4) {
            cs.prepare(x * 1000, z * 1000, 16, 256);
            int lo = 0, hi = 0;
            for (int i = 0; i < 256; i++) { if (cs.surfaceY[i] < cs.surfaceY[lo]) lo = i; if (cs.surfaceY[i] > cs.surfaceY[hi]) hi = i; }
            int rise = cs.surfaceY[hi] - Math.max(63, cs.surfaceY[lo]);
            if (rise > most) { most = rise; best = new int[]{x * 1000 + (lo & 15) * 256, z * 1000 + (lo >> 4) * 256}; }
        }
        return best;
    }

    private static ColumnSampler sampler(GeoChunkGenerator gen) {
        return new ColumnSampler(gen.model(), GeoChunkGenerator.MIN_Y, GeoChunkGenerator.MIN_Y + GeoChunkGenerator.HEIGHT);
    }

    private static void write(GeoChunkGenerator gen, String name, int px, int pz) throws Exception {
        var places = VIEW.tiles(px, pz);
        FarTile[] tiles = new FarTile[places.size()];
        AtomicInteger next = new AtomicInteger();
        long t0 = System.nanoTime();
        Thread[] threads = new Thread[4];
        Throwable[] failed = {null};
        for (int i = 0; i < threads.length; i++) (threads[i] = new Thread(() -> {
            LodColumns source = new LodColumns();
            FarTile.Builder b = new FarTile.Builder();
            LodColumns.Sink sink = new LodColumns.Sink() {
                int column = -1, end;
                @Override public void segment(int c, int from, int to, BlockState s) {
                    if (c != column) { column = c; end = Integer.MIN_VALUE; }
                    from = Math.max(from, end);        // Geoforge lets a building or tree start inside the ground
                    if (to <= from) return;
                    b.run(c, from, to, Block.getId(s));
                    end = to;
                }
                @Override public void tints(int c, int grass, int foliage, int water) { if (c == 0) column = -1; b.tints(c, grass, foliage, water); }
            };
            try {
                for (int k; (k = next.getAndIncrement()) < tiles.length; ) {
                    var p = places.get(k);
                    int size = FarTile.N << p.level();
                    b.begin();
                    source.fill(gen, p.x() * size, p.z() * size, 1 << p.level(), FarTile.N, sink);
                    tiles[k] = b.build(p.level(), p.x(), p.z());
                }
            } catch (Throwable t) { synchronized (failed) { failed[0] = t; } }
        })).start();
        for (Thread t : threads) t.join();
        if (failed[0] != null) throw new IllegalStateException(failed[0]);
        Path dir = Files.createDirectories(Path.of(System.getProperty("farfield.captureDir", "captures")));
        TreeSet<Integer> states = new TreeSet<>();
        long bytes = 0;
        try (var o = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(dir.resolve(name + ".view"))))) {
            o.writeInt(0xFA4F1E1D); o.writeInt(px); o.writeInt(pz); o.writeInt(VIEW.half()); o.writeInt(VIEW.levels());
            o.writeInt(tiles.length);
            for (FarTile t : tiles) { byte[] d = TileCodec.encode(t); bytes += d.length; o.writeInt(d.length); o.write(d); for (int p : t.palette) states.add(p); }
            // what each block looks like: map colour, which tint it takes (1 grass, 2 foliage, 3 water), light level
            o.writeInt(states.size());
            for (int id : states) {
                BlockState s = Block.stateById(id);
                int tint = s.is(Blocks.WATER) ? 3 : s.is(BlockTags.LEAVES) ? 2 : s.is(Blocks.GRASS_BLOCK) ? 1 : 0;
                o.writeInt(id); o.writeInt(s.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col); o.writeByte(tint); o.writeByte(s.getLightEmission());
            }
        }
        long runs = 0;
        for (FarTile t : tiles) runs += t.runs();
        Farfield.LOG.info(String.format("CAPTURE %s at %d %d: %d tiles, %.2f M runs, %.1f MB, %.1f s", name, px, pz, tiles.length, runs / 1e6, bytes / 1e6, (System.nanoTime() - t0) / 1e9));
    }

}
