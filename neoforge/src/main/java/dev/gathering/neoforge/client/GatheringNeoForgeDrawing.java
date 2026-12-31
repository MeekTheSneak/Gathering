package dev.gathering.neoforge.client;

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
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * How the mod's own drawing is joined to the game's on NeoForge: what draws a card in a hand, the hand of cards on a
 * seated player, what is dyed.
 * <p>Apart from the rest of the client's setup because the game changes these more than anything else in it: 1.21.1
 * has its own copy of this file.
 */
@EventBusSubscriber(value = Dist.CLIENT, modid = Gathering.MOD_ID)
final class GatheringNeoForgeDrawing {

    private GatheringNeoForgeDrawing() {
    }

    /** Hands over the two things of the game's own drawing that vanilla keeps to itself and NeoForge opens. */
    static void bind() {
        GuiMesh.bind(new GuiMesh.Surface() {
            @Override
            public ScreenRectangle scissorOf(GuiGraphicsExtractor graphics) {
                return graphics.peekScissorStack();
            }

            @Override
            public void add(GuiGraphicsExtractor graphics, GuiElementRenderState element) {
                graphics.submitGuiElementRenderState(element);
            }
        });
        TableMarkings.bind(RenderType::create);
    }

    /**
     * The hand of cards a seated player holds, onto every skin the game draws players with.
     * <p>Both skins, because "default" and "slim" are two models and a layer added to one of them
     * is a hand of cards that half the players at the table do not have.
     */
    @SubscribeEvent
    public static void onAddLayers(
            net.neoforged.neoforge.client.event.EntityRenderersEvent.AddLayers event) {
        for (net.minecraft.world.entity.player.PlayerModelType skin : event.getSkins()) {
            net.minecraft.client.renderer.entity.player.AvatarRenderer<net.minecraft.client.player.AbstractClientPlayer>
                    renderer = event.getPlayerRenderer(skin);
            if (renderer != null) {
                renderer.addLayer(new HandOfCardsLayer(renderer));
            }
        }
    }

    /**
     * What draws a card and a pack, by the names their items' definitions give: a card in a hand shows its
     * printed face, and a pack its set's own symbol.
     */
    @SubscribeEvent
    public static void onRegisterSpecialModels(
            net.neoforged.neoforge.client.event.RegisterSpecialModelRendererEvent event) {
        event.register(Gathering.id(GatheringContent.CARD_ID), CardItemRenderer.Unbaked.CODEC);
        event.register(Gathering.id(GatheringContent.PACK_ID), PackItemRenderer.Unbaked.CODEC);
    }

    /** What is dyed, felted or engraved. The list is {@link BlockTints}', which the other loader reads too. */
    @SubscribeEvent
    public static void onRegisterBlockColors(
            net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.BlockTintSources event) {
        BlockTints.forEach((tint, block) -> event.register(List.of(tint), block));
    }

    @SubscribeEvent
    public static void onRegisterItemColors(
            net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.ItemTintSources event) {
        ItemTints.forEach(event::register);
    }
}
