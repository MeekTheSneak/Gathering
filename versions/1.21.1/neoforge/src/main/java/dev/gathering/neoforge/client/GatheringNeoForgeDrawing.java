package dev.gathering.neoforge.client;

import dev.gathering.Gathering;
import dev.gathering.client.BlockTints;
import dev.gathering.client.CardItemRenderer;
import dev.gathering.client.HandOfCardsLayer;
import dev.gathering.client.ItemTints;
import dev.gathering.client.PackItemRenderer;
import dev.gathering.item.GatheringContent;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/** How the mod's own drawing is joined to the game's on NeoForge, for Minecraft 1.21.1. */
@SuppressWarnings("removal") // The bus: a loader old enough to need it said is still one this runs on.
@EventBusSubscriber(value = Dist.CLIENT, modid = Gathering.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
final class GatheringNeoForgeDrawing {

    private GatheringNeoForgeDrawing() {
    }

    /** Nothing to hand over here: 1.21.1 lets anybody draw straight to the screen. */
    static void bind() {
    }

    /**
     * The hand of cards a seated player holds, onto every skin the game draws players with.
     * <p>Both skins, because "default" and "slim" are two models and a layer added to one of them
     * is a hand of cards that half the players at the table do not have.
     */
    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            PlayerRenderer renderer = event.getSkin(skin);
            if (renderer != null) {
                renderer.addLayer(new HandOfCardsLayer(renderer));
            }
        }
    }

    /**
     * Attaches the card's own renderer, so a card in hand shows its printed face, and the pack's, its set's symbol.
     * <p>Through the event rather than {@code Item#initializeClient}, which is deprecated for
     * removal - and which would have forced a NeoForge-only subclass of an item that otherwise
     * has no loader-specific behavior at all.
     */
    @SubscribeEvent
    public static void onRegisterClientExtensions(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return CardItemRenderer.instance();
            }
        }, GatheringContent.CARD.get());
        event.registerItem(new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return PackItemRenderer.instance();
            }
        }, GatheringContent.PACK.get());
    }

    /** What is dyed, felted or engraved. The list is {@link BlockTints}', which the other loader reads too. */
    @SubscribeEvent
    public static void onRegisterBlockColors(RegisterColorHandlersEvent.Block event) {
        BlockTints.forEach(event::register);
    }

    @SubscribeEvent
    public static void onRegisterItemColors(RegisterColorHandlersEvent.Item event) {
        ItemTints.forEach(event::register);
    }
}
