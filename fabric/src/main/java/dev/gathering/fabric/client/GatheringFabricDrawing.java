package dev.gathering.fabric.client;

import dev.gathering.Gathering;
import dev.gathering.client.BlockTints;
import dev.gathering.client.CardItemRenderer;
import dev.gathering.client.GuiMesh;
import dev.gathering.client.HandOfCardsLayer;
import dev.gathering.client.ItemTints;
import dev.gathering.client.PackItemRenderer;
import dev.gathering.client.TableMarkings;
import dev.gathering.item.GatheringContent;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.color.item.ItemTintSources;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;

/**
 * How the mod's own drawing is joined to the game's on Fabric: what draws a card in a hand, the hand of cards on a
 * seated player, what is dyed.
 * <p>Apart from the rest of the client's setup because the game changes these more than anything else in it: 1.21.1
 * has its own copy of this file.
 */
final class GatheringFabricDrawing {

    private GatheringFabricDrawing() {
    }

    static void bind() {
        // Cards draw their own printed face rather than a generic icon, and a pack its set's symbol: what
        // draws them, by the names their items' definitions give.
        SpecialModelRenderers.ID_MAPPER.put(Gathering.id(GatheringContent.CARD_ID), CardItemRenderer.Unbaked.CODEC);
        SpecialModelRenderers.ID_MAPPER.put(Gathering.id(GatheringContent.PACK_ID), PackItemRenderer.Unbaked.CODEC);
        ItemTints.forEach(ItemTintSources.ID_MAPPER::put);
        // What is dyed, felted or engraved. The list is BlockTints', which the other loader reads too.
        BlockTints.forEach((tint, block) -> BlockColorRegistry.register(List.of(tint), block));
        // The two things of the game's own drawing that vanilla keeps to itself and Fabric opens.
        GuiMesh.bind(new GuiMesh.Surface() {
            @Override
            public ScreenRectangle scissorOf(GuiGraphicsExtractor graphics) {
                return graphics.scissorStack.peek();
            }

            @Override
            public void add(GuiGraphicsExtractor graphics, GuiElementRenderState element) {
                graphics.guiRenderState.addGuiElement(element);
            }
        });
        TableMarkings.bind(RenderType::create);

        // The hand of cards a seated player holds. Every player renderer the game has, because
        // "default" and "slim" are two models and a layer added to one is a hand of cards half
        // the table does not have.
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
                    if (renderer instanceof AvatarRenderer<?> player) {
                        helper.register(new HandOfCardsLayer(player));
                    }
                });
    }
}
