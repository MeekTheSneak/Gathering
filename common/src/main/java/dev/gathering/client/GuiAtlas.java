package dev.gathering.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.gui.GuiMetadataSection;
import net.minecraft.client.resources.metadata.gui.GuiSpriteScaling;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;

/**
 * The game's own sheet of GUI sprites: finding one on it, asking how it is meant to be stretched, and drawing it.
 * <p>Where the sheet is kept and how a sprite is tinted change with the game, so 1.21.1 has its own copy of this
 * file. Everything the mod draws with a sprite goes through {@link GatheringSprites}, which uses this.
 * <p>Client-only.
 */
final class GuiAtlas {

    private GuiAtlas() {
    }

    /** The sprite of this name, or the game's missing one. */
    static TextureAtlasSprite sprite(Minecraft client, Identifier name) {
        return client.getAtlasManager().getAtlasOrThrow(AtlasIds.GUI).getSprite(name);
    }

    /** How whoever painted this sprite said it stretches, which is "whole" when they did not say. */
    static GuiSpriteScaling scalingOf(TextureAtlasSprite drawn) {
        return drawn.contents().getAdditionalMetadata(GuiMetadataSection.TYPE).orElse(GuiMetadataSection.DEFAULT).scaling();
    }

    /** Draws a sprite by name, scaled as its metadata says. White is as it was painted. */
    static void draw(GuiGraphicsExtractor graphics, Identifier name, int x, int y, int width, int height, int color) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, name, x, y, width, height, color);
    }

    /** Stretches one picture over a box, whatever its metadata says. */
    static void stretch(GuiGraphicsExtractor graphics, TextureAtlasSprite drawn, int x, int y, int width, int height,
            int color) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, drawn, x, y, width, height, color);
    }
}
