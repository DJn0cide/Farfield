package com.farfield.mod;

import com.farfield.api.FarWorld;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/** Far terrain data for every world of a game run on this machine: Geoforge planets, the game's own Overworld, Nether and End, and what other mods add. */
public final class Farfield implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("Farfield");
    private static final ResourceLocation LATE = ResourceLocation.fromNamespaceAndPath("farfield", "late");
    static final boolean GEOFORGE = FabricLoader.getInstance().isModLoaded("geoforge");
    private static final List<FarService> services = new ArrayList<>();
    private static final List<RealLand> reals = new ArrayList<>();
    private static final List<Ahead> aheads = new ArrayList<>();

    @Override
    public void onInitialize() {
        // after Geoforge's own start: it makes the source of structures ready there
        ServerLifecycleEvents.SERVER_STARTED.addPhaseOrdering(Event.DEFAULT_PHASE, LATE);
        ServerLifecycleEvents.SERVER_STARTED.register(LATE, server -> {
            if (!server.isDedicatedServer()) for (ServerLevel level : server.getAllLevels()) open(level);
            if (System.getProperty("farfield.noise") != null) NoiseCheck.run(server);
            if (System.getProperty("farfield.ahead") != null) AheadCheck.run(server);
        });
        ServerChunkEvents.CHUNK_LOAD.register(RealLand::chunkLoaded);
        ServerLifecycleEvents.SERVER_STOPPING.register(Farfield::close);
        if (GEOFORGE) Checks.register(LATE);
    }

    static Land land(ServerLevel level) {
        Land l = GEOFORGE ? GeoLand.of(level) : null;
        return l != null ? l : NoiseLand.of(level);
    }

    private static void open(ServerLevel level) {
        String name = level.dimension().location().toString();
        try {
            Land land = land(level);
            if (land == null) { LOG.info("{}: no far land, its generator {} is of a kind of its own", name, level.getChunkSource().getGenerator().getClass().getName()); return; }
            FarService service = new FarService(land);
            services.add(service);
            FarWorld.set(name, service);
            RealLand real = new RealLand(level, land, service::changed);
            reals.add(real);
            service.real(real);
            BlockChanges.wanted = true;
            real.loadedBefore();
            if (!Boolean.getBoolean("farfield.noAhead")) aheads.add(new Ahead(level, service, real));
        } catch (java.io.IOException e) { LOG.error("{}: the world's real chunks cannot be kept, far land is guessed land only", name, e);
        } catch (RuntimeException | LinkageError e) { LOG.error("{}: no far land", name, e); }
    }

    private static void close(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) FarWorld.set(level.dimension().location().toString(), null);
        BlockChanges.wanted = false;
        for (Ahead a : aheads) a.close();
        for (FarService s : services) s.close();
        for (RealLand r : reals) r.close();
        services.clear();
        aheads.clear();
        reals.clear();
    }

    /** Debug tools for Geoforge's land: a class of its own, or the game would look for Geoforge's classes without it. */
    private static final class Checks {
        static void register(ResourceLocation late) {
            if (System.getProperty("farfield.check") != null) ServerLifecycleEvents.SERVER_STARTED.register(late, HeightCheck::run);
            if (System.getProperty("farfield.real") != null) ServerLifecycleEvents.SERVER_STARTED.register(late, RealCheck::run);
            if (System.getProperty("farfield.caves") != null) ServerLifecycleEvents.SERVER_STARTED.register(late, CaveCheck::run);
            if (System.getProperty("farfield.capture") != null) ServerLifecycleEvents.SERVER_STARTED.register(late, Capture::run);
        }
    }
}
