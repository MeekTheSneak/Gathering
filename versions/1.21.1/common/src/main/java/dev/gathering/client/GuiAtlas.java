package dev.gathering.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.gui.GuiSpriteScaling;
import net.minecraft.resources.ResourceLocation;

/**
 * The game's own sheet of GUI sprites, as 1.21.1 keeps it.
 * <p>1.21.1 tints whatever is drawn next rather than being told the tint of one sprite, so each of these sets it and
 * puts it back.
 * <p>Client-only.
 */
final class GuiAtlas {

    private GuiAtlas() {
    }

    static TextureAtlasSprite sprite(Minecraft client, ResourceLocation name) {
        return client.getGuiSprites().getSprite(name);
    }

    static GuiSpriteScaling scalingOf(TextureAtlasSprite drawn) {
        return Minecraft.getInstance().getGuiSprites().getSpriteScaling(drawn);
    }

    static void draw(GuiGraphics graphics, ResourceLocation name, int x, int y, int width, int height, int color) {
        tinted(graphics, color, () -> graphics.blitSprite(name, x, y, width, height));
    }

    static void stretch(GuiGraphics graphics, TextureAtlasSprite drawn, int x, int y, int width, int height,
            int color) {
        tinted(graphics, color, () -> graphics.blit(x, y, 0, width, height, drawn));
    }

    /**
     * Draws in this color, with whatever is see-through seen through.
     * <p>The blending has to be asked for: some of what the game draws turns it off, and a sprite drawn after that
     * came out as a solid box.
     */
    static void tinted(GuiGraphics graphics, int color, Runnable drawing) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        if (color == 0xFFFFFFFF) {
            drawing.run();
            return;
        }
        graphics.setColor(
                ((color >> 16) & 0xFF) / 255f,
                ((color >> 8) & 0xFF) / 255f,
                (color & 0xFF) / 255f,
                ((color >>> 24) & 0xFF) / 255f);
        drawing.run();
        graphics.setColor(1f, 1f, 1f, 1f);
    }
}
