package com.farfield.mod;

import com.geoforge.core.GeoSettings;
import com.geoforge.mod.api.GeoClimate;
import com.geoforge.mod.world.GeoChunkGenerator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;

/** A Geoforge planet. Touched only when Geoforge is there: this class needs its classes. */
record GeoLand(ServerLevel level, GeoChunkGenerator gen) implements Land {
    static Land of(ServerLevel level) { return level.getChunkSource().getGenerator() instanceof GeoChunkGenerator gen ? new GeoLand(level, gen) : null; }

    @Override public double radius() { var m = gen.model(); return m.settings.mapWidth() / m.hScale() / (2 * Math.PI); }
    @Override public double latitude(double z) { var m = gen.model(); return m.l0.latitude(m.toMapZ(z)); }
    @Override public int floor() { return GeoChunkGenerator.MIN_Y; }
    @Override public boolean caves() { return true; }
    @Override public int plant(int blockState) { return GeoClimate.plant(Block.stateById(blockState)); }
    @Override public boolean seasons(double x0, double z0, double step, int across, double y0, double yStep, int high, byte[] out) {
        return GeoClimate.plants(level, x0, z0, step, across, y0, yStep, high, out);
    }
    @Override public String about() { return "worldgen " + worldgen() + ", " + gen.model().settings; }

    /** Asked while running: written plainly, Java copies the number into this class, and a newer Geoforge would go on with land of the older one. */
    private static int worldgen() {
        try { return GeoSettings.class.getField("WORLDGEN_VERSION").getInt(null); } catch (ReflectiveOperationException e) { return GeoSettings.WORLDGEN_VERSION; }
    }
    @Override public Maker maker() { return new TileMaker(gen, true); }

    /** Runs the generator's steps on chunks of our own without touching what it notes for the game's. */
    static void apart(Runnable steps) { com.geoforge.mod.api.PrivateChunks.run(steps); }
}
