package dev.gathering.client;

import java.util.Objects;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;

/**
 * How the flat markings on a table are drawn: see-through color with no picture, in the order it was laid down.
 * <p>The game has exactly this, under the name of its debugging quads, but for one thing: it sorts them by how far
 * away each is before drawing them. The markings on a table lie a hair apart, one over another, so which is nearer
 * depends on where the table is seen from, and a mat's felt came out over the buttons printed on it from one side
 * of the room. Each marking is laid over what it belongs on, so the order they were laid in is the right one from
 * everywhere.
 * <p>Making a render type is not something the game lets everybody do, so each loader hands over the way it can.
 * <p>Client-only.
 */
public final class TableMarkings {

    /** Makes a render type of a name and a setup, which is the game's own to do. */
    @FunctionalInterface
    public interface Maker {
        RenderType make(String name, RenderSetup setup);
    }

    private static volatile Maker maker;
    private static RenderType type;

    private TableMarkings() {
    }

    /** Bound once, by the loader's client init. */
    public static void bind(Maker bound) {
        maker = Objects.requireNonNull(bound, "maker");
    }

    /** Render thread only. */
    static RenderType type() {
        if (type == null) {
            Maker bound = maker;
            if (bound == null) {
                throw new IllegalStateException(
                        "Nothing to make a render type with is bound; the loader's client init must call bind");
            }
            type = bound.make("gathering_table_markings", RenderSetup.builder(RenderPipelines.DEBUG_QUADS)
                    .setOitPipelines(RenderPipelines.OIT_DEBUG_QUADS)
                    .createRenderSetup());
        }
        return type;
    }
}
