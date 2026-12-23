package com.farfield.mod;

import com.farfield.core.FarTile;
import com.farfield.core.FarView;
import com.farfield.core.TileCodec;
import com.geoforge.core.model.ColumnSampler;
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
    /** -Dfarfield.captureFast: without real structures, as the game makes them at first. */
    private static final boolean STRUCTURES = !Boolean.getBoolean("farfield.captureFast");

    /** -Dfarfield.captureRough: the quick first version of every tile. */
    private static final boolean ROUGH = Boolean.getBoolean("farfield.captureRough");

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
        var perLevel = new java.util.concurrent.atomic.AtomicLongArray(VIEW.levels());
        long t0 = System.nanoTime();
        Thread[] threads = new Thread[4];
        Throwable[] failed = {null};
        for (int i = 0; i < threads.length; i++) (threads[i] = new Thread(() -> {
            TileMaker maker = new TileMaker(gen, STRUCTURES);
            try {
                for (int k; (k = next.getAndIncrement()) < tiles.length; ) {
                    var p = places.get(k);
                    long t = System.nanoTime();
                    tiles[k] = ROUGH ? maker.makeRough(p.level(), p.x(), p.z()) : maker.make(p.level(), p.x(), p.z(), true);
                    perLevel.addAndGet(p.level(), System.nanoTime() - t);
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
        StringBuilder each = new StringBuilder("CAPTURE ms a tile by level:");
        for (int l = 0; l < VIEW.levels(); l++) { int level = l; each.append(String.format(" %.1f", perLevel.get(l) / 1e6 / places.stream().filter(p -> p.level() == level).count())); }
        Farfield.LOG.info(each.toString());
        Farfield.LOG.info("CAPTURE structures: {}", com.geoforge.mod.structure.LodStructures.report());
        Files.write(dir.resolve(name + ".structures"), com.geoforge.mod.structure.LodStructures.list());
        long runs = 0;
        for (FarTile t : tiles) runs += t.runs();
        Farfield.LOG.info(String.format("CAPTURE %s at %d %d: %d tiles, %.2f M runs, %.1f MB, %.1f s", name, px, pz, tiles.length, runs / 1e6, bytes / 1e6, (System.nanoTime() - t0) / 1e9));
    }

}
