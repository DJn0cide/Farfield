package com.farfield.mod;

import com.farfield.core.FarTile;

import java.util.function.BooleanSupplier;

/** Where guessed land comes from: Geoforge's planet ({@link GeoLand}) or any world the game makes from noise or layers ({@link NoiseLand}). */
interface Land {
    /** In blocks; so large that it is flat for a world that is no planet. */
    double radius();
    double latitude(double z);
    int floor();
    /** Does it know the big caves deep under the land? */
    default boolean caves() { return false; }
    /** As in {@link com.farfield.api.FarWorld#seasons}. */
    default boolean seasons(double x0, double z0, double step, int across, double y0, double yStep, int high, byte[] out) { return false; }
    default int plant(int blockState) { return 0; }
    /** Real chunks are kept as long as this stays the same. */
    String about();
    /** One per thread. */
    Maker maker();

    interface Maker {
        FarTile make(int level, int x, int z, boolean wait);
        FarTile makeRough(int level, int x, int z);
        FarTile makeCaves(int level, int x, int z);
        /** After make: are the structures in it, too? */
        boolean complete();
        /** Gets the structures of a place ready, up to seconds: are there any? Null when it was stopped. */
        Boolean structures(int level, int x, int z, BooleanSupplier stop);
    }
}
