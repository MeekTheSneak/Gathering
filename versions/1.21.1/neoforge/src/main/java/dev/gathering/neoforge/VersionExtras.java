package dev.gathering.neoforge;

import dev.gathering.Gathering;
import dev.gathering.core.sealed.ShopTier;
import dev.gathering.neoforge.compat.SableWorldSpace;
import dev.gathering.neoforge.compat.create.CreateCompat;
import dev.gathering.neoforge.compat.create.client.GatheringPonderPlugin;
import dev.gathering.village.GatheringVillagers;
import dev.gathering.village.VillagerListings;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.village.VillagerTradesEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** What only 1.21.1 needs set up as the mod starts: Create and Sable, which are made for it, and its villagers. */
final class VersionExtras {

    private static final Logger LOGGER = LoggerFactory.getLogger(Gathering.MOD_NAME);

    private VersionExtras() {
    }

    static void install(IEventBus modBus) {
        // Create's display sources, only where Create is installed. Named through a class loaded
        // after asking, so a server without Create never touches a class of Create's.
        if (ModList.get().isLoaded("create")) {
            CreateCompat.init(modBus);
            // And its Ponder scenes, on a client. In client setup's queued work rather than here: mod
            // constructors run in parallel, Ponder's plugin list is not guarded, and Create's own mods
            // add theirs from their constructors. Ponder reads the list once loading completes.
            if (FMLEnvironment.dist.isClient()) {
                modBus.addListener((FMLClientSetupEvent setup) -> setup.enqueueWork(GatheringPonderPlugin::register));
            }
        }
        // Tables on Sable's moving structures, only where Sable's companion library is installed - Sable brings it.
        // Named after asking, like Create above, so without it no class naming the library is ever loaded.
        if (ModList.get().isLoaded("sablecompanion")) {
            SableWorldSpace.install();
            LOGGER.info("Tables follow Sable's moving structures");
        }
        NeoForge.EVENT_BUS.addListener(VersionExtras::onVillagerTrades);
    }

    private static void onVillagerTrades(VillagerTradesEvent event) {
        if (event.getType() != GatheringVillagers.SHOPKEEPER.get()) {
            return;
        }
        for (int level = 1; level <= ShopTier.LEVELS; level++) {
            event.getTrades().get(level).addAll(VillagerListings.at(level));
        }
    }
}
