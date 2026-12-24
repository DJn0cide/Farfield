package com.farfield.mod;

import com.farfield.api.FarWorld;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Far terrain data for Geoforge worlds. Without Geoforge the mod does nothing at all. */
public final class Farfield implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("Farfield");
    private static final ResourceLocation LATE = ResourceLocation.fromNamespaceAndPath("farfield", "late");
    private static FarService service;
    private static RealLand real;

    @Override
    public void onInitialize() {
        if (!FabricLoader.getInstance().isModLoaded("geoforge")) { LOG.info("no Geoforge: inactive"); return; }
        // after Geoforge's own start: it makes the source of structures ready there
        ServerLifecycleEvents.SERVER_STARTED.addPhaseOrdering(Event.DEFAULT_PHASE, LATE);
        ServerLifecycleEvents.SERVER_STARTED.register(LATE, server -> {
            if (!server.isDedicatedServer() && server.overworld().getChunkSource().getGenerator() instanceof com.geoforge.mod.world.GeoChunkGenerator gen) {
                FarWorld.set(service = new FarService(gen));
                try {
                    real = new RealLand(server.overworld(), gen, service::changed);
                    service.real(real);
                    BlockChanges.wanted = true;
                    real.loadedBefore();
                } catch (java.io.IOException e) { LOG.error("the world's real chunks cannot be kept: far land is guessed land only", e); }
            }
        });
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk) -> { RealLand r = real; if (r != null && level == r.level()) r.loaded(chunk); });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            FarWorld.set(null);
            BlockChanges.wanted = false;
            if (service != null) service.close();
            if (real != null) real.close();
            service = null;
            real = null;
        });
        if (System.getProperty("farfield.check") != null) ServerLifecycleEvents.SERVER_STARTED.register(LATE, HeightCheck::run);
        if (System.getProperty("farfield.real") != null) ServerLifecycleEvents.SERVER_STARTED.register(LATE, RealCheck::run);
        if (System.getProperty("farfield.caves") != null) ServerLifecycleEvents.SERVER_STARTED.register(LATE, CaveCheck::run);
        if (System.getProperty("farfield.capture") != null) ServerLifecycleEvents.SERVER_STARTED.register(LATE, Capture::run);
    }
}
