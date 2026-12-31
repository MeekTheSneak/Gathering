package dev.gathering.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import java.util.Arrays;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;
import org.joml.Vector2f;

/**
 * Any number of four-cornered pieces, put on the screen as one thing.
 * <p>The game draws a screen in two halves: a screen says what there is, and later all of it is drawn at
 * once. What it can be told is a rectangle, a picture in a rectangle, writing or an item - and a card
 * turned in the hand, a wrapper creasing as it tears and a frame cut into tiles are none of those. This is
 * how the mod says those: points, four to a piece, handed over as one element with one picture behind it.
 * <p>One element rather than one a piece is the point of it, twice over. Each element is a rectangle the
 * game tests against every other to find out what is on top of what, so a ring of four hundred tiles was
 * four hundred of those questions - and the pieces of one element are drawn in the order they were put in,
 * which is what a card lying over its own shadow needs.
 * <p>Points are moved by the pose they are put in under, there and then: the pose is long gone by the time
 * they are drawn. Four to a piece, from the top left and round by the bottom, which is the way the game
 * winds its own.
 * <p>Client thread only.
 */
public final class GuiMesh implements GuiElementRenderState {

    /** Where an element goes, and what trims it: neither is the game's to give to everybody. See the loaders. */
    public interface Surface {

        /** What is being drawn on is trimmed to this, or null when it is not. */
        ScreenRectangle scissorOf(GuiGraphicsExtractor graphics);

        void add(GuiGraphicsExtractor graphics, GuiElementRenderState element);
    }

    private static volatile Surface surface;

    /** Bound once, by the loader's client init. */
    public static void bind(Surface bound) {
        surface = Objects.requireNonNull(bound, "surface");
    }

    /** Across, down, and where in the picture: four numbers a point. */
    private static final int STRIDE = 4;

    private final GuiGraphicsExtractor graphics;
    private final Matrix3x2fc pose;
    private final RenderPipeline pipeline;
    private final TextureSetup texture;
    private final boolean pictured;
    private final Vector2f moved = new Vector2f();

    private float[] points = new float[STRIDE * 64];
    private int[] colors = new int[64];
    private int count;
    private float left = Float.POSITIVE_INFINITY;
    private float top = Float.POSITIVE_INFINITY;
    private float right = Float.NEGATIVE_INFINITY;
    private float bottom = Float.NEGATIVE_INFINITY;
    private ScreenRectangle scissor;
    private ScreenRectangle bounds;

    private GuiMesh(GuiGraphicsExtractor graphics, RenderPipeline pipeline, TextureSetup texture, boolean pictured) {
        this.graphics = graphics;
        this.pose = new Matrix3x2f(graphics.pose());
        this.pipeline = pipeline;
        this.texture = texture;
        this.pictured = pictured;
    }

    /** Pieces of flat color. */
    static GuiMesh colored(GuiGraphicsExtractor graphics) {
        return new GuiMesh(graphics, RenderPipelines.GUI, TextureSetup.noTexture(), false);
    }

    /** Pieces of this picture. */
    static GuiMesh pictured(GuiGraphicsExtractor graphics, Identifier picture) {
        AbstractTexture found = Minecraft.getInstance().getTextureManager().getTexture(picture);
        return new GuiMesh(graphics, RenderPipelines.GUI_TEXTURED,
                TextureSetup.singleTexture(found.getTextureView(), found.getSampler()), true);
    }

    /** One corner of a piece of flat color. */
    GuiMesh point(float x, float y, int color) {
        return point(x, y, 0f, 0f, color);
    }

    /**
     * One corner of a piece.
     *
     * @param u     how far across the picture this corner is, from nothing to one
     * @param v     and how far down it
     * @param color what the picture is tinted by, or white to leave it alone
     */
    GuiMesh point(float x, float y, float u, float v, int color) {
        if (count == colors.length) {
            colors = Arrays.copyOf(colors, count * 2);
            points = Arrays.copyOf(points, count * 2 * STRIDE);
        }
        pose.transformPosition(x, y, moved);
        int at = count * STRIDE;
        points[at] = moved.x;
        points[at + 1] = moved.y;
        points[at + 2] = u;
        points[at + 3] = v;
        colors[count++] = color;
        left = Math.min(left, moved.x);
        top = Math.min(top, moved.y);
        right = Math.max(right, moved.x);
        bottom = Math.max(bottom, moved.y);
        return this;
    }

    /** An upright rectangle of flat color, given by its edges. */
    GuiMesh box(float x1, float y1, float x2, float y2, int color) {
        return point(x1, y1, color).point(x1, y2, color).point(x2, y2, color).point(x2, y1, color);
    }

    /** Hands it over to be drawn, over everything it overlaps that was handed over before it. */
    void draw() {
        if (count == 0) {
            return;
        }
        Surface onto = surface;
        if (onto == null) {
            throw new IllegalStateException("No surface to draw on is bound; the loader's client init must call bind");
        }
        scissor = onto.scissorOf(graphics);
        int across = Mth.floor(left);
        int down = Mth.floor(top);
        ScreenRectangle covers = new ScreenRectangle(across, down, Mth.ceil(right) - across, Mth.ceil(bottom) - down);
        bounds = scissor == null ? covers : scissor.intersection(covers);
        onto.add(graphics, this);
    }

    @Override
    public void buildVertices(VertexConsumer consumer) {
        for (int index = 0; index < count; index++) {
            int at = index * STRIDE;
            VertexConsumer corner = consumer.addVertex(points[at], points[at + 1], 0f);
            if (pictured) {
                corner.setUv(points[at + 2], points[at + 3]);
            }
            corner.setColor(colors[index]);
        }
    }

    @Override
    public RenderPipeline pipeline() {
        return pipeline;
    }

    @Override
    public TextureSetup textureSetup() {
        return texture;
    }

    @Override
    public ScreenRectangle scissorArea() {
        return scissor;
    }

    @Override
    public ScreenRectangle bounds() {
        return bounds;
    }
}
