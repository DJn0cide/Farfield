package com.farfield.mod;

import com.geoforge.core.GeoSettings;
import com.geoforge.mod.world.GeoChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGenerator;

/** A Geoforge planet. Touched only when Geoforge is there: this class needs its classes. */
record GeoLand(GeoChunkGenerator gen) implements Land {
    static Land of(ChunkGenerator g) { return g instanceof GeoChunkGenerator gen ? new GeoLand(gen) : null; }

    @Override public double radius() { var m = gen.model(); return m.settings.mapWidth() / m.hScale() / (2 * Math.PI); }
    @Override public double latitude(double z) { var m = gen.model(); return m.l0.latitude(m.toMapZ(z)); }
    @Override public int floor() { return GeoChunkGenerator.MIN_Y; }
    @Override public boolean caves() { return true; }
    @Override public String about() { return "worldgen " + GeoSettings.WORLDGEN_VERSION + ", " + gen.model().settings; }
    @Override public Maker maker() { return new TileMaker(gen, true); }
}
