package dev.gathering.client;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/**
 * The few things the screens and the table camera ask of the game itself, as 1.21.1 answers them.
 * <p>The newer copy of this file says what each of these is for.
 * <p>Client-only.
 */
final class GameUi {

    private GameUi() {
    }

    /**
     * An item in a slot is drawn at a depth of 150 and more, so a panel drawn after it at no depth at all still
     * came out behind it. The game puts its own tooltips at 400 for the same reason.
     */
    static void lift(GuiGraphics graphics, float far) {
        graphics.pose().pushPose();
        graphics.pose().translate(0f, 0f, far);
    }

    static void lower(GuiGraphics graphics) {
        graphics.pose().popPose();
    }

    static void backdrop(Screen screen, GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        screen.renderBackground(graphics, mouseX, mouseY, partialTick);
    }

    static void underneath(Screen back, GuiGraphics graphics, int width, int height, int pointedAt,
            float partialTick) {
        if (back.width != width || back.height != height) {
            back.resize(Minecraft.getInstance(), width, height);
        }
        back.render(graphics, pointedAt, pointedAt, partialTick);
        // Everything the parent drew, put on the screen before the one in front draws a pixel.
        // Text goes into a batch that is drawn when somebody empties it rather than when it
        // was written, and a batch left full outlives whatever is drawn next: the deck
        // screen's mana glyphs sat on top of the sleeve picker that had covered them, because
        // they were still queued when the panel went down. A screen drawn underneath has to
        // be finished being drawn.
        graphics.flush();
        // And its depth forgotten. The board draws some of itself lifted off the screen's plane -
        // the writing along its top among it - and anything the screen in front then drew at the
        // ordinary depth went behind it: the guide's panel had the board's top row showing through it.
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
    }

    static void tooltip(Screen screen, GuiGraphics graphics, Font font, List<FormattedCharSequence> lines,
            ClientTooltipPositioner placed, int mouseX, int mouseY) {
        screen.setTooltipForNextRenderPass(lines, placed, true);
    }

    static void slant(GuiGraphics graphics, float slope) {
        graphics.pose().last().pose().mul(new Matrix4f().m10(slope));
    }

    static MultiLineEditBox writingBox(Font font, int x, int y, int width, int height, Component placeholder,
            Component name) {
        return new MultiLineEditBox(font, x, y, width, height, placeholder, name);
    }

    static void face(GuiGraphics graphics, PlayerSkin skin, int x, int y, int size, int color) {
        GuiAtlas.tinted(graphics, color, () -> PlayerFaceRenderer.draw(graphics, skin, x, y, size));
    }

    static void savingIndicator(GuiGraphics graphics) {
        Minecraft client = Minecraft.getInstance();
        client.gui.renderSavingIndicator(graphics, client.getTimer());
    }

    static boolean isHudHidden() {
        return Minecraft.getInstance().options.hideGui;
    }

    static void hideTheHud(boolean hidden) {
        Minecraft.getInstance().options.hideGui = hidden;
    }

    static float fieldOfViewModifier(AbstractClientPlayer player) {
        return player.getFieldOfViewModifier();
    }

    static Vec3 cameraPosition() {
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
    }

    /**
     * Drawing the level is where 1.21.1 works its light out and puts the camera where the player is, and neither can
     * wait for the board to close. Left to the drawing, a block's light waits until the world is next drawn, and
     * what the server sends about light waits in a queue and is then run all at once - a furnace going on and off
     * beside the table would fill it for as long as the game went on. And the camera is where every sound is heard
     * from, which for a table carried by a moving structure is somewhere else every frame.
     */
    static void keepTheWorldGoing() {
        Minecraft client = Minecraft.getInstance();
        ClientLevel level = client.level;
        if (level == null) {
            return;
        }
        // As the level's own drawing does it, every frame.
        level.pollLightUpdates();
        level.getChunkSource().getLightEngine().runLightUpdates();
        Entity seen = client.getCameraEntity() == null ? client.player : client.getCameraEntity();
        if (seen != null) {
            float partialTick = level.tickRateManager().isEntityFrozen(seen)
                    ? 1.0F
                    : client.getTimer().getGameTimeDeltaPartialTick(true);
            client.gameRenderer.getMainCamera().setup(level, seen,
                    !client.options.getCameraType().isFirstPerson(), client.options.getCameraType().isMirrored(),
                    partialTick);
        }
    }
}
