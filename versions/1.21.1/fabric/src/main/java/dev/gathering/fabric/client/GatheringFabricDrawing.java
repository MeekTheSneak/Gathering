package dev.gathering.fabric.client;

import dev.gathering.client.BlockTints;
import dev.gathering.client.CardFaceRenderer;
import dev.gathering.client.HandOfCardsLayer;
import dev.gathering.client.ItemTints;
import dev.gathering.client.PackFaceRenderer;
import dev.gathering.item.GatheringContent;
import dev.gathering.registry.Registered;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.rendering.v1.BuiltinItemRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.level.block.Block;

/** How the mod's own drawing is joined to the game's on Fabric, for Minecraft 1.21.1. */
final class GatheringFabricDrawing {

    private GatheringFabricDrawing() {
    }

    static void bind() {
        // Cards draw their own printed face rather than a generic icon, and a pack its set's symbol.
        BuiltinItemRendererRegistry.INSTANCE.register(GatheringContent.CARD.get(),
                (stack, matrices, buffers, light, overlay) ->
                        CardFaceRenderer.render(stack, matrices, buffers, light));
        BuiltinItemRendererRegistry.INSTANCE.register(GatheringContent.PACK.get(),
                (stack, matrices, buffers, light, overlay) ->
                        PackFaceRenderer.render(stack, matrices, buffers, light));
        // What is dyed, felted or engraved. The lists are the ones the other loader reads too.
        BlockTints.forEach(ColorProviderRegistry.BLOCK::register);
        ItemTints.forEach(ColorProviderRegistry.ITEM::register);
        // The same thing the model's render_type says on NeoForge, said the way Fabric asks for it: the
        // case is glass, and glass drawn in the solid layer is a gray panel with a card hidden behind it.
        // Every wood of it. Only the plain case was named here when the case came in eleven woods, so on
        // this loader the other ten drew their glass solid; tools/texturecheck.py now fails on a model
        // that asks for a layer this file does not give its block.
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutout(),
                GatheringContent.allOf(GatheringContent.Woodwork.DISPLAY_CASE).stream()
                        .map(Registered::get)
                        .toArray(Block[]::new));
        // The hand of cards a seated player holds. Every player renderer the game has, because
        // "default" and "slim" are two models and a layer added to one is a hand of cards half
        // the table does not have.
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
            if (renderer instanceof PlayerRenderer player) {
                helper.register(new HandOfCardsLayer(player));
            }
        });
    }
}
