package com.farfield.mod;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Far terrain data for Geoforge worlds. Without Geoforge the mod does nothing at all. */
public final class Farfield implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("Farfield");

    @Override
    public void onInitialize() {
        if (!FabricLoader.getInstance().isModLoaded("geoforge")) { LOG.info("no Geoforge: inactive"); return; }
        if (System.getProperty("farfield.capture") != null) ServerLifecycleEvents.SERVER_STARTED.register(Capture::run);
    }
}
