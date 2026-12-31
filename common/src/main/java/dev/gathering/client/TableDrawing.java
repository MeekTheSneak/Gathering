package dev.gathering.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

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

    /** Corners, handed to the game as one piece. */
    private static final class Sheet extends Corners implements SubmitNodeCollector.CustomGeometryRenderer {

        private Sheet(boolean pictured) {
            super(pictured);
        }

        private int submit(PoseStack poseStack, SubmitNodeCollector nodes, RenderType type) {
            if (isEmpty()) {
                return 0;
            }
            nodes.submitCustomGeometry(poseStack, type, this);
            return 1;
        }

        @Override
        public void render(PoseStack.Pose pose, VertexConsumer into) {
            long since = RenderProbe.start();
            layInto(pose, into);
            RenderProbe.lap("mini.flush", since);
        }
    }
}
