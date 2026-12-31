package dev.gathering.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * One table as it looks this frame, written down so it can be handed to the game in a few large pieces.
 * <p>The game draws the world in two halves: what there is to draw is taken down first, and drawn afterwards
 * from what was taken down. A table interleaves three kinds of thing - the flat markings, the writing on
 * them, and the cards - and a piece handed over for every slot, every label and every card would be two or
 * three hundred of them at a four-seat game, each one sorted, posed and drawn by itself. Drawing a table that
 * way was most of what a table cost when it was measured. So the board writes itself down here as it is worked
 * out, and what is handed over is one piece for the markings, one for each picture anything is cut from, and
 * the writing.
 * <p>Cut-out first, which is solid, then the markings, then the writing: the game draws everything solid
 * before anything see-through, and the writing is asked for a place later than the markings. The markings are
 * drawn in the order they were laid down rather than sorted by how far off each is, which is what the game
 * would otherwise do: each names the layer it lies on, and laid down in order a recess always lands on the felt
 * under it, from wherever the table is seen. See {@link TableMarkings}.
 * <p>Places are the table's own block's, so what is written down is where a thing is on the table whatever the
 * camera is doing. Written again every frame into the same memory: a table is drawn every frame it is in sight.
 * <p>Render thread only.
 */
final class TableDrawing {

    /** Everything cut from one picture, by the picture, in the order each was first asked for. */
    private final Map<Identifier, Sheet> cut = new LinkedHashMap<>();

    private final Sheet markings = new Sheet(false);

    /** Sheets of a frame gone by, to be written on again: a table shows different cards from one turn to the next. */
    private final List<Sheet> spare = new ArrayList<>();

    private final List<Line> writing = new ArrayList<>();
    private int lines;

    /** Wipes everything off, keeping the memory it was written in. */
    void clear() {
        for (Sheet sheet : cut.values()) {
            sheet.clear();
            spare.add(sheet);
        }
        cut.clear();
        markings.clear();
        lines = 0;
    }

    /** Where flat color is laid: corners, four to a piece, each with a place and a color. */
    VertexConsumer markings() {
        return markings;
    }

    /** Where pieces cut from this picture are laid: corners, four to a piece, with everything a solid thing has. */
    VertexConsumer cutFrom(Identifier picture) {
        Sheet sheet = cut.get(picture);
        if (sheet == null) {
            sheet = spare.isEmpty() ? new Sheet(true) : spare.removeLast();
            cut.put(picture, sheet);
        }
        return sheet;
    }

    /** Writes a line in font pixels, under this pose. */
    void write(Matrix4f pose, FormattedCharSequence words, float x, float y, int color, int light) {
        if (lines == writing.size()) {
            writing.add(new Line());
        }
        Line line = writing.get(lines++);
        line.pose.set(pose);
        line.words = words;
        line.x = x;
        line.y = y;
        line.color = color;
        line.light = light;
    }

    /**
     * Hands it over, at the table's block.
     *
     * @return how many pieces that was, which is about how many draw calls the table costs
     */
    int submit(PoseStack poseStack, SubmitNodeCollector nodes) {
        int pieces = 0;
        for (Map.Entry<Identifier, Sheet> sheet : cut.entrySet()) {
            pieces += sheet.getValue().submit(poseStack, nodes, RenderTypes.entityCutoutCull(sheet.getKey()));
        }
        pieces += markings.submit(poseStack, nodes, TableMarkings.type());
        for (int index = 0; index < lines; index++) {
            Line line = writing.get(index);
            poseStack.pushPose();
            poseStack.mulPose(line.pose);
            nodes.order(OVER_THE_MARKINGS).submitText(poseStack, line.x, line.y, line.words, false,
                    Font.DisplayMode.NORMAL, line.light, line.color, 0, 0);
            poseStack.popPose();
        }
        return pieces + (lines > 0 ? 1 : 0);
    }

    /** The game draws a place's writing before its flat color, so writing over a marking is a place later. */
    private static final int OVER_THE_MARKINGS = 1;

    /** One line of writing, and how it lies. */
    private static final class Line {
        private final Matrix4f pose = new Matrix4f();
        private FormattedCharSequence words;
        private float x;
        private float y;
        private int color;
        private int light;
    }

    /**
     * Corners, written down as they are drawn and drawn again from what was written down.
     * <p>Takes them the way the game's own buffers do, so what lays them does not know the difference.
     */
    private static final class Sheet implements VertexConsumer, SubmitNodeCollector.CustomGeometryRenderer {

        /** Across, up and along; where in the picture; and which way it faces: eight numbers a corner. */
        private static final int STRIDE = 8;

        /** Whether these are pieces of a picture, lit and facing somewhere, or flat color alone. */
        private final boolean pictured;
        private final Vector3f moved = new Vector3f();
        private float[] corners = new float[STRIDE * 64];
        private int[] colors = new int[64];
        private int[] lights = new int[64];
        private int count;

        private Sheet(boolean pictured) {
            this.pictured = pictured;
        }

        private void clear() {
            count = 0;
        }

        private int submit(PoseStack poseStack, SubmitNodeCollector nodes, RenderType type) {
            if (count == 0) {
                return 0;
            }
            nodes.submitCustomGeometry(poseStack, type, this);
            return 1;
        }

        @Override
        public void render(PoseStack.Pose pose, VertexConsumer into) {
            long since = RenderProbe.start();
            Matrix4f place = pose.pose();
            for (int index = 0; index < count; index++) {
                int at = index * STRIDE;
                place.transformPosition(corners[at], corners[at + 1], corners[at + 2], moved);
                into.addVertex(moved.x, moved.y, moved.z).setColor(colors[index]);
                if (pictured) {
                    pose.transformNormal(corners[at + 5], corners[at + 6], corners[at + 7], moved);
                    into.setUv(corners[at + 3], corners[at + 4])
                            .setOverlay(OverlayTexture.NO_OVERLAY)
                            .setLight(lights[index])
                            .setNormal(moved.x, moved.y, moved.z);
                }
            }
            RenderProbe.lap("mini.flush", since);
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (count == colors.length) {
                corners = Arrays.copyOf(corners, count * 2 * STRIDE);
                colors = Arrays.copyOf(colors, count * 2);
                lights = Arrays.copyOf(lights, count * 2);
            }
            int at = count++ * STRIDE;
            corners[at] = x;
            corners[at + 1] = y;
            corners[at + 2] = z;
            return this;
        }

        @Override
        public VertexConsumer setColor(int argb) {
            colors[count - 1] = argb;
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            return setColor(alpha << 24 | red << 16 | green << 8 | blue);
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            int at = (count - 1) * STRIDE;
            corners[at + 3] = u;
            corners[at + 4] = v;
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            lights[count - 1] = v << 16 | u & 0xFFFF;
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            int at = (count - 1) * STRIDE;
            corners[at + 5] = x;
            corners[at + 6] = y;
            corners[at + 7] = z;
            return this;
        }

        /** Nothing on a table is hurt or about to blow up, so what is laid over it is always nothing. */
        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }
    }
}
