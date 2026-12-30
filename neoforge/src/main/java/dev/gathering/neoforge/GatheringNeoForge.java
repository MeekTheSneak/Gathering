package dev.gathering.neoforge;

import dev.gathering.Gathering;
import dev.gathering.platform.Platform;
import dev.gathering.service.CardDataService;
import dev.gathering.service.CollationService;
import dev.gathering.service.ServerSettings;
import java.io.IOException;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * NeoForge entry point.
 * <p>Does three things and no more: register content, provide the platform service, and own
 * the card pipeline's lifetime. Everything else lives in {@code common} or, better, in
 * {@code core}.
 */
@Mod(Gathering.MOD_ID)
public final class GatheringNeoForge {

    private static final Logger LOGGER = LoggerFactory.getLogger(Gathering.MOD_NAME);

    private CardDataService cardData;
    private CollationService collation;

    public GatheringNeoForge(IEventBus modBus, net.neoforged.fml.ModContainer container) {
        GatheringRegistration.bootstrap(modBus);
        // The Config button beside this mod in the mods list opens its settings, as Create's does: the
        // text size, reduced motion and the rest are wanted before a table has ever been sat at, and
        // the table's menu was the only way in.
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) {
            dev.gathering.neoforge.client.GatheringNeoForgeClient.registerConfigScreen(container);
        }
        // Create's display sources, only where Create is installed. Named through a class loaded
        // after asking, so a server without Create never touches a class of Create's.
        if (net.neoforged.fml.ModList.get().isLoaded("create")) {
            dev.gathering.neoforge.compat.create.CreateCompat.init(modBus);
            // And its Ponder scenes, on a client. In client setup's queued work rather than here: mod
            // constructors run in parallel, Ponder's plugin list is not guarded, and Create's own mods
            // add theirs from their constructors. Ponder reads the list once loading completes.
            if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) {
                modBus.addListener((net.neoforged.fml.event.lifecycle.FMLClientSetupEvent setup) -> setup.enqueueWork(
                        dev.gathering.neoforge.compat.create.client.GatheringPonderPlugin::register));
            }
        }

        // Tables on Sable's moving structures, only where Sable's companion library is installed - Sable brings it.
        // Named after asking, like Create above, so without it no class naming the library is ever loaded.
        if (net.neoforged.fml.ModList.get().isLoaded("sablecompanion")) {
            dev.gathering.neoforge.compat.SableWorldSpace.install();
            LOGGER.info("Tables follow Sable's moving structures");
        }

        // Game bus: these are things happening in the game, not mod setup.
        NeoForge.EVENT_BUS.addListener(this::onServerStarting);
        NeoForge.EVENT_BUS.addListener(this::onServerStopped);
        // One real tick, for work that has to happen on a later one. server.execute is not
        // that: called on the server thread it runs the task inline, so a throttle that waited
        // by re-queueing re-entered itself instead. See dev.gathering.server.ServerTicks.
        NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.event.tick.ServerTickEvent.Post tick) ->
                        dev.gathering.server.ServerTicks.tick(tick.getServer()));
        NeoForge.EVENT_BUS.addListener(GatheringNeoForge::onVillagerTrades);
        NeoForge.EVENT_BUS.addListener(dev.gathering.neoforge.loot.NestedLootPools::onLoad);
        NeoForge.EVENT_BUS.addListener(GatheringNeoForge::onEntityInteract);
        // A player's wants list, read when they arrive and let go when they leave. Both are
        // needed: without the first a client draws its first collection screen with no marks
        // on it, and without the second a long-running server holds every list ever read.
        NeoForge.EVENT_BUS.addListener(GatheringNeoForge::onPlayerJoined);
        NeoForge.EVENT_BUS.addListener(GatheringNeoForge::onPlayerLeft);
        // And when they respawn, which is when what came for them on the death screen is handed over.
        NeoForge.EVENT_BUS.addListener(GatheringNeoForge::onPlayerRespawned);

        LOGGER.info("{} loaded. {}", Gathering.MOD_NAME, Gathering.FAN_CONTENT_DISCLAIMER);
    }

    /**
     * Before the levels are made rather than once they are up. The spawn chunks generate in between,
     * and a village among them was built from pools the card shop had not been added to yet - which
     * in a new world is the village most likely to be the first one anybody walks into. Fabric's own
     * starting event is already this early.
     */
    private void onServerStarting(ServerAboutToStartEvent event) {
        // First, before anything is warmed or any work is queued: this stamps the run that
        // everything started here belongs to, and says where the save is that owns whatever
        // gets written down. See dev.gathering.server.ServerRun.
        dev.gathering.server.ServerRun.started(event.getServer());
        ServerSettings.load(Platform.get());
        try {
            cardData = CardDataService.start(Platform.get());
            collation = CollationService.start(Platform.get());
        } catch (IOException e) {
            // Without a cache directory there is no card pipeline, and every later failure
            // would be a confusing symptom of this one.
            throw new IllegalStateException("Could not open the Gathering card metadata cache", e);
        }
        // runcheck: a log line and nothing else, which belongs to no world.
        cardData.warmCache().thenAccept(count -> LOGGER.info("Card metadata cache warmed: {} printings", count));
        dev.gathering.server.CurrentSet.resolve();
        dev.gathering.server.SealedLoot.warm();
        dev.gathering.server.Archive.warm();
        dev.gathering.server.CardShop.clear();
        dev.gathering.server.LoanerDecks.warm();
        dev.gathering.service.Rewards.reload();
        // The one line the access transformer exists for. Everything about which building
        // goes into which pool is LocalGameStore's; this reaches the list.
        dev.gathering.village.LocalGameStore.addToVillages(event.getServer(),
                (pool, building, times) -> {
                    for (int copy = 0; copy < times; copy++) {
                        pool.templates.add(building);
                    }
                });
    }

    /** What a card shop's keeper sells, at each of their levels. */
    private static void onPlayerJoined(
            net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
            dev.gathering.server.PlayerGone.arrived(player);
        }
    }

    private static void onPlayerRespawned(
            net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerRespawnEvent event) {
        // The new player: the event fires once the respawned one is on the server.
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
            dev.gathering.server.PlayerGone.respawned(player);
        }
    }

    private static void onPlayerLeft(
            net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
            // One list, shared with Fabric. Kept as calls here once, and the trade cleanup
            // was written, correct, and wired into neither loader.
            dev.gathering.server.PlayerGone.left(player);
        }
    }

    private static void onVillagerTrades(
            net.neoforged.neoforge.event.village.VillagerTradesEvent event) {
        if (event.getType() != dev.gathering.village.GatheringVillagers.SHOPKEEPER.get()) {
            return;
        }
        for (int level = 1; level <= dev.gathering.core.sealed.ShopTier.LEVELS; level++) {
            event.getTrades().get(level).addAll(dev.gathering.village.ShopTrades.at(level));
        }
    }

    /**
     * Brings a shopkeeper's counter back in step before anybody looks at it.
     * <p>Here rather than on a tick because this is the only moment it matters, and because a
     * villager nobody is talking to is a villager whose offers nobody can see.
     */
    private static void onEntityInteract(
            net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract event) {
        if (event.getTarget() instanceof net.minecraft.world.entity.npc.Villager villager) {
            dev.gathering.village.Shopkeepers.refresh(villager);
        }
    }

    private void onServerStopped(ServerStoppedEvent event) {
        // The generation moves on first, so anything still in flight is already out of date
        // when it lands rather than publishing into whatever world opens next. Then the
        // executors are closed, and only then is the state cleared - clearing while a worker
        // could still write into it is the race this order exists to close.
        dev.gathering.server.ServerRun.stopped();
        if (cardData != null) {
            cardData.close();
            cardData = null;
        }
        if (collation != null) {
            collation.close();
            collation = null;
        }
        dev.gathering.server.ServerState.forgetTheWorld();
    }
}
