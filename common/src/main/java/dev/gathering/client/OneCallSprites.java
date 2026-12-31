package dev.gathering.client;

import dev.gathering.core.ui.SpriteTiles;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.gui.GuiSpriteScaling;

/**
 * Draws a GUI sprite exactly as {@code GuiGraphicsExtractor#blitSprite} does, as one element of the screen
 * rather than nine.
 * <p>The game cuts a nine-sliced sprite into nine and hands each over on its own, to be tested against
 * everything else on the screen for what is on top of what. That is fine for a button and adds up on a
 * board, where every mat, slot and card has a frame round it. The cutting is {@link SpriteTiles}, a
 * statement-for-statement port of the game's; this puts every piece into one {@link GuiMesh}.
 * <p><b>The same picture, not a similar one.</b> The vertices, texture coordinates and order are the
 * game's, taken from {@code GuiGraphicsExtractor#innerBlit}.
 * <p>Client thread only.
 */
final class OneCallSprites {

    private OneCallSprites() {
    }

    /**
     * Draws this sprite into this box the way the game would, as one element.
     *
     * @param color what it is tinted by, alpha included; white leaves it as it was painted
     */
    static void blit(GuiGraphicsExtractor graphics, TextureAtlasSprite sprite, int x, int y, int width, int height,
            int color) {
        if (width == 0 || height == 0) {
            return;
        }
        GuiSpriteScaling scaling = GatheringSprites.scalingOf(sprite);
        if (scaling instanceof GuiSpriteScaling.NineSlice nine && nine.stretchInner()) {
            // None of ours are, but a resource pack may ask for its middle stretched rather than tiled,
            // and there is then nothing to save: the game draws it as nine quads.
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, width, height, color);
            return;
        }
        Quads quads = new Quads(GuiMesh.pictured(graphics, sprite.atlasLocation()), sprite, color);
        if (scaling instanceof GuiSpriteScaling.NineSlice nine) {
            GuiSpriteScaling.NineSlice.Border border = nine.border();
            SpriteTiles.nineSlice(nine.width(), nine.height(),
                    border.left(), border.top(), border.right(), border.bottom(),
                    x, y, width, height, quads);
        } else if (scaling instanceof GuiSpriteScaling.Tile tile) {
            SpriteTiles.tiled(x, y, width, height, 0, 0,
                    tile.width(), tile.height(), tile.width(), tile.height(), quads);
        } else {
            // Stretched: the whole picture into the whole box, from the sprite's own corners
            // rather than from fractions of it, which is how the game draws this one.
            quads.quad(x, x + width, y, y + height,
                    sprite.getU0(), sprite.getU1(), sprite.getV0(), sprite.getV1());
        }
        quads.mesh.draw();
    }

    /** Turns pieces into corners in the mesh: the body of the game's per-tile blit. */
    private record Quads(GuiMesh mesh, TextureAtlasSprite sprite, int color) implements SpriteTiles.Piece {

        @Override
        public void blit(int textureWidth, int textureHeight, int u, int v, int x, int y, int width, int height) {
            // As fractions of the painted size, cast before dividing - the game's own arithmetic,
            // so the texture coordinates come out to the same float.
            quad(x, x + width, y, y + height,
                    sprite.getU((float) u / (float) textureWidth),
                    sprite.getU((float) (u + width) / (float) textureWidth),
                    sprite.getV((float) v / (float) textureHeight),
                    sprite.getV((float) (v + height) / (float) textureHeight));
        }

        /** Four corners in the game's order. */
        void quad(int x1, int x2, int y1, int y2, float minU, float maxU, float minV, float maxV) {
            mesh.point(x1, y1, minU, minV, color)
                    .point(x1, y2, minU, maxV, color)
                    .point(x2, y2, maxU, maxV, color)
                    .point(x2, y1, maxU, minV, color);
        }
    }
}
