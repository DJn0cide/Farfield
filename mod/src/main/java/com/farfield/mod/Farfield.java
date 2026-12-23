package com.farfield.mod;

import com.farfield.api.FarWorld;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Far terrain data for Geoforge worlds. Without Geoforge the mod does nothing at all. */
public final class Farfield implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("Farfield");
    private static FarService service;

    @Override
    public void onInitialize() {
        if (!FabricLoader.getInstance().isModLoaded("geoforge")) { LOG.info("no Geoforge: inactive"); return; }
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            if (!server.isDedicatedServer() && server.overworld().getChunkSource().getGenerator() instanceof com.geoforge.mod.world.GeoChunkGenerator gen)
                FarWorld.set(service = new FarService(gen));
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            FarWorld.set(null);
            if (service != null) service.close();
            service = null;
        });
        if (System.getProperty("farfield.check") != null) ServerLifecycleEvents.SERVER_STARTED.register(HeightCheck::run);
        if (System.getProperty("farfield.capture") != null) ServerLifecycleEvents.SERVER_STARTED.register(Capture::run);
    }
}
