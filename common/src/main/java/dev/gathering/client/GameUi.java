package dev.gathering.client;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3x2f;

/**
 * The few things the screens and the table camera ask of the game itself that it answers differently from one
 * version to the next. 1.21.1 has its own copy of this file.
 * <p>Client-only.
 */
final class GameUi {

    private GameUi() {
    }

    /**
     * Draws what comes next in front of everything within this far of the screen, items in slots among it, until
     * {@link #lower}.
     * <p>For 1.21.1, which draws a screen into the same depth as the world: an item lies some way in front of the
     * screen it is on, and whatever is to cover it has to be further forward still. This game lays a screen down
     * in the order it is asked to, so what is drawn later is in front already and there is nothing to do.
     */
    static void lift(GuiGraphicsExtractor graphics, float far) {
    }

    /** Ends what {@link #lift} began. */
    static void lower(GuiGraphicsExtractor graphics) {
    }

    /**
     * What a screen that draws its own buttons has to put behind itself first.
     * <p>For 1.21.1, where a screen draws its own background as it draws itself. Here the game has put it down
     * already, and may only do it once: it blurs what is behind a screen one time a frame.
     */
    static void backdrop(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
    }

    /**
     * Draws a screen as the picture behind another one that is this size.
     *
     * @param pointedAt where the cursor is said to be, both ways: off the screen
     */
    static void underneath(Screen back, GuiGraphicsExtractor graphics, int width, int height, int pointedAt,
            float partialTick) {
        if (back.width != width || back.height != height) {
            back.resize(width, height);
        }
        // As the game draws a screen of its own: what is behind it, then the screen, a layer each.
        back.extractBackground(graphics, pointedAt, pointedAt, partialTick);
        graphics.nextStratum();
        back.extractRenderState(graphics, pointedAt, pointedAt, partialTick);
        // And a layer of its own for the one in front. What is written and what is painted go to the window
        // separately within a layer, and a screen drawn underneath has to be finished being drawn:
        // the deck screen's mana glyphs once sat on top of the sleeve picker that had covered them.
        graphics.nextStratum();
    }

    /** These lines beside the cursor, over everything, placed by this rather than wherever the game would. */
    static void tooltip(Screen screen, GuiGraphicsExtractor graphics, Font font, List<FormattedCharSequence> lines,
            ClientTooltipPositioner placed, int mouseX, int mouseY) {
        graphics.setTooltipForNextFrame(font, lines, placed, mouseX, mouseY, true);
    }

    /**
     * Slants what is drawn next: a point goes this much further across for each step down.
     * <p>For what lies along the tapered edge of a panel.
     */
    static void slant(GuiGraphicsExtractor graphics, float slope) {
        graphics.pose().mul(new Matrix3x2f(1f, 0f, slope, 1f, 0f, 0f));
    }

    /** A box to write several lines in. */
    static MultiLineEditBox writingBox(Font font, int x, int y, int width, int height, Component placeholder,
            Component name) {
        return MultiLineEditBox.builder()
                .setX(x)
                .setY(y)
                .setPlaceholder(placeholder)
                .build(font, width, height, name);
    }

    /** A player's face, in this color; white is as it is. */
    static void face(GuiGraphicsExtractor graphics, PlayerSkin skin, int x, int y, int size, int color) {
        PlayerFaceExtractor.extractRenderState(graphics, skin, x, y, size, color);
    }

    /** The game's own sign that it is saving, where it always is. */
    static void savingIndicator(GuiGraphicsExtractor graphics) {
        Minecraft client = Minecraft.getInstance();
        client.gui.hud.extractSavingIndicator(graphics, client.getDeltaTracker());
    }

    static boolean isHudHidden() {
        return Minecraft.getInstance().gui.hud.isHidden();
    }

    /** The game has a switch for it and no way to say which side it should be on. */
    static void hideTheHud(boolean hidden) {
        Hud hud = Minecraft.getInstance().gui.hud;
        if (hud.isHidden() != hidden) {
            hud.toggle();
        }
    }

    /** What running, a bow or a spyglass does to how wide this player sees, as the game works it out. */
    static float fieldOfViewModifier(AbstractClientPlayer player) {
        Minecraft client = Minecraft.getInstance();
        return player.getFieldOfViewModifier(
                client.options.getCameraType().isFirstPerson(), client.options.fovEffectScale().get().floatValue());
    }

    /** Where the world is being seen from. */
    static Vec3 cameraPosition() {
        return Minecraft.getInstance().gameRenderer.mainCamera().position();
    }

    /**
     * What drawing the world does each frame that is not drawing, for a frame that leaves the world undrawn.
     * <p>For 1.21.1. This game works its light out and puts the camera where the player is before it draws
     * anything, whether or not it draws the world.
     */
    static void keepTheWorldGoing() {
    }
}
