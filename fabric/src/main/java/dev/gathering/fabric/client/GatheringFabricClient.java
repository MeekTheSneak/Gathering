package dev.gathering.fabric.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.gathering.Gathering;
import dev.gathering.client.BlockTints;
import dev.gathering.client.CardItemRenderer;
import dev.gathering.client.CardZoomOverlay;
import dev.gathering.client.ClientCardCache;
import dev.gathering.client.ClientFetching;
import dev.gathering.client.ClientHoverState;
import dev.gathering.client.ClientNetworking;
import dev.gathering.client.ClientPayloads;
import dev.gathering.client.GuiMesh;
import dev.gathering.client.GuiThemeOption;
import dev.gathering.client.ItemTints;
import dev.gathering.client.PackItemRenderer;
import dev.gathering.client.TableMarkings;
import dev.gathering.client.DeckContentsScreen;
import dev.gathering.client.ZoomKeyState;
import dev.gathering.item.GatheringContent;
import dev.gathering.service.CardNameLookup;
import dev.gathering.service.DeckScreenHook;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.item.ItemTintSources;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;

/**
 * Client setup for Fabric, mirroring the NeoForge one.
 * <p>Entry point is declared as {@code client} in fabric.mod.json, so a dedicated server
 * never loads this class or anything it names.
 */
public final class GatheringFabricClient implements ClientModInitializer {

    /** Hold to read a card. Deliberately a hold, not a toggle: reading is momentary. */
    private static final KeyMapping ZOOM_KEY = new KeyMapping(
            "key." + Gathering.MOD_ID + ".zoom",
            InputConstants.Type.KEYBOARD,
            InputConstants.KEY_LALT,
            dev.gathering.client.TableShortcuts.CATEGORY);

    /** One clientbound route, applied on the client thread. Generic so the type needs no cast. */
    private static <T extends net.minecraft.network.protocol.common.custom.CustomPacketPayload>
            void receive(ClientPayloads.Route<T> route) {
        ClientPlayNetworking.registerGlobalReceiver(route.type(), (payload, context) ->
                context.client().execute(() -> route.apply().accept(payload)));
    }

    @Override
    public void onInitializeClient() {
        KeyMappingHelper.registerKeyMapping(ZOOM_KEY);
        // The table's verbs, from the shared list. See the note in the NeoForge client.
        for (KeyMapping mapping : dev.gathering.client.TableShortcuts.all()) {
            KeyMappingHelper.registerKeyMapping(mapping);
        }
        // And kept out of the game's key lookup. Fabric keeps vanilla's, which holds one mapping per key and is
        // rebuilt from every mapping there is, so a verb on Q, / or 1 took that key from the game: Drop, the
        // command line and the first hotbar slot stopped working with the mod installed (seen with
        // :fabric:runKeyScene). The table's verbs are only ever read inside the table's screen, by matching a
        // press against the key they are bound to, so they need no place in that lookup - and out of it they
        // still sit in the Controls screen, where they can be moved and are saved with the rest.
        KeyMapping.ALL.values().removeIf(dev.gathering.client.TableShortcuts.all()::contains);
        KeyMapping.resetMapping();

        CardNameLookup.Binding.bind(ClientCardCache.get());
        DeckScreenHook.Binding.bind(hand -> Minecraft.getInstance().gui.setScreen(new DeckContentsScreen(hand)));
        dev.gathering.service.DeckMadeHook.Binding.bind((handle, deck) ->
                dev.gathering.client.ClientNetworking.send(
                        new dev.gathering.network.DeckMadePayload(handle, deck)));
        CardZoomOverlay.bindKeyState(ZoomKeyState.of(ZOOM_KEY, () -> KeyMappingHelper.getBoundKeyOf(ZOOM_KEY)));
        CardZoomOverlay.bindKeyName(ZOOM_KEY::getTranslatedKeyMessage);
        dev.gathering.client.TableShortcuts.bindKeyLookup(KeyMappingHelper::getBoundKeyOf);
        dev.gathering.client.RecentThings.bindServerLookup(
                dev.gathering.client.WhichServer::name);
        ClientNetworking.bindSender(ClientPlayNetworking::send);
        // The client's half of the protocol check: answer with our number. A development run may
        // pretend to another, which is how a mismatched pair is tried without building two jars.
        int ours = net.fabricmc.loader.api.FabricLoader.getInstance().isDevelopmentEnvironment()
                ? Integer.getInteger("gathering.pretendProtocol", dev.gathering.network.GatheringProtocol.VERSION)
                : dev.gathering.network.GatheringProtocol.VERSION;
        net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking.registerGlobalReceiver(
                dev.gathering.fabric.ProtocolCheck.TYPE,
                (question, context) -> context.responseSender().sendPacket(new dev.gathering.fabric.ProtocolCheck(ours)));
        ClientFetching.identifyAs(
                Gathering.MOD_NAME + " client (+https://github.com/MeekTheSneak/Gathering)");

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

        // The miniature on the table top, which is what makes a table worth more than a menu.
        // The hand of cards a seated player holds. Every player renderer the game has, because
        // "default" and "slim" are two models and a layer added to one is a hand of cards half
        // the table does not have.
        net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback.EVENT
                .register((entityType, renderer, helper, context) -> {
                    if (renderer instanceof net.minecraft.client.renderer.entity.player.AvatarRenderer<?> player) {
                        helper.register(new dev.gathering.client.HandOfCardsLayer(player));
                    }
                });
        net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry.register(
                GatheringContent.TABLE_ENTITY.get(),
                dev.gathering.client.TableMiniatureRenderer::new);
        // And the tournament floating over a Scorekeeper's Desk.
        net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry.register(
                GatheringContent.SCOREKEEPERS_DESK_ENTITY.get(),
                dev.gathering.client.ScorekeepersDeskRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry.register(
                GatheringContent.DISPLAY_CASE_ENTITY.get(),
                dev.gathering.client.DisplayCaseRenderer::new);
        // A chair's seat is never drawn: the chair is the block, and the seat is only what is sat on.
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                GatheringContent.CHAIR_SEAT.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);

        // What happens when each clientbound payload arrives is ClientPayloads', shared with
        // NeoForge; this loader only registers a receiver for each and gets the work onto the
        // client thread. Checked against the protocol first, so a payload the server can send
        // and this client cannot apply stops the client starting rather than going missing.
        ClientPayloads.checkCovers(dev.gathering.network.GatheringProtocol.TO_CLIENT);
        for (ClientPayloads.Route<?> route : ClientPayloads.ROUTES) {
            receive(route);
        }

        // Vanilla keeps the hovered slot private to the container screen, so the tooltip
        // callback - which already knows which stack it is describing - is where the overlay
        // learns it.
        // Fabric has no cancellable tooltip render event, so the tooltip is emptied instead
        // and vanilla skips drawing it. Safe here because this only ever fires for a card,
        // and a card has no tooltip image - an empty list plus an image is what would throw.
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
            ClientHoverState.setHovered(stack);
            if (CardZoomOverlay.replacesTooltipFor(stack)) {
                lines.clear();
            }
        });

        // The tooltip callback only fires when there is a tooltip, so without clearing first
        // the last card the cursor touched would keep answering for every empty slot after it.
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) ->
                ScreenEvents.beforeExtract(screen).register(
                        (rendered, graphics, mouseX, mouseY, tickDelta) -> ClientHoverState.clear()));

        // Which look the mod draws itself with, put in the game's own video settings. The
        // condition and the widget are in :common so both loaders offer exactly the same row.
        ScreenEvents.AFTER_INIT.register(
                (client, screen, width, height) -> GuiThemeOption.addTo(screen));

        ClientTickEvents.END_CLIENT_TICK.register(dev.gathering.client.ClientTicks::tick);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(
                client -> dev.gathering.client.ClientTicks.stopping());

        HudElementRegistry.addLast(Gathering.id("overlay"), (graphics, tickDelta) -> {
            // With a screen open the screen hook draws it. The HUD still renders under an
            // open screen, so without this the zoom drew from both hooks at once - a doubled
            // backdrop and a full-screen card fighting the screen's own panel. NeoForge's
            // HUD hook has the same guard.
            if (Minecraft.getInstance().gui.screen() != null) {
                return;
            }
            dev.gathering.client.EventHud.render(graphics,
                    Minecraft.getInstance().getWindow().getGuiScaledWidth(),
                    Minecraft.getInstance().getWindow().getGuiScaledHeight());
            CardZoomOverlay.render(
                    graphics,
                    Minecraft.getInstance().getWindow().getGuiScaledWidth(),
                    Minecraft.getInstance().getWindow().getGuiScaledHeight());
            // Last, so a notice said while a screen was open carries on being readable over
            // the world once the screen that prompted it has gone.
            dev.gathering.client.ScreenNotice.render(graphics,
                    Minecraft.getInstance().getWindow().getGuiScaledWidth(),
                    Minecraft.getInstance().getWindow().getGuiScaledHeight());
        });

        // Over an open screen the inspect panel needs its own hook; drawn after the screen
        // so it sits above slots and the vanilla tooltip it replaces.
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) ->
                ScreenEvents.afterExtract(screen).register(
                        (rendered, graphics, mouseX, mouseY, tickDelta) -> {
                            CardZoomOverlay.renderAtCursor(
                                    graphics,
                                    client.getWindow().getGuiScaledWidth(),
                                    client.getWindow().getGuiScaledHeight(),
                                    mouseX,
                                    mouseY);
                            // And over that: whatever the mod has just been asked and answered.
                            dev.gathering.client.ScreenNotice.render(graphics,
                                    client.getWindow().getGuiScaledWidth(),
                                    client.getWindow().getGuiScaledHeight());
                        }));

        // Fabric says this from the network thread when it is the connection that dropped, and what is
        // forgotten is read by the client's own thread every frame, so it is handed over to be done there.
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                client.execute(dev.gathering.client.ClientState::forgetTheServer));
    }
}
