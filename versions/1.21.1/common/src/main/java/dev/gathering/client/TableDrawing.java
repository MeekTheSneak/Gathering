package dev.gathering.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

/**
 * One table as it looks this frame, written down so it can be drawn in a few large pieces.
 * <p>A table interleaves three kinds of thing - the flat markings, the writing on them, and the cards - and every
 * change from one to the next is another draw call: two or three hundred of them at a four-seat game, which was
 * most of what a table cost when it was measured. So the board writes itself down here as it is worked out, and is
 * drawn as one piece for the markings, one for each picture anything is cut from, and the writing.
 * <p>Cut-out first, which is solid, then the markings, then the writing.
 * <p>Places are the table's own block's. Written again every frame into the same memory: a table is drawn every
 * frame it is in sight. The newer copy of this file hands the same pieces to a game that takes them down first and
 * draws them after.
 * <p>Render thread only.
 */
final class TableDrawing {

    /** Everything cut from one picture, by the picture, in the order each was first asked for. */
    private final Map<ResourceLocation, Sheet> cut = new LinkedHashMap<>();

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
    VertexConsumer cutFrom(ResourceLocation picture) {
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
     * Draws it, at the table's block.
     *
     * @return how many pieces that was, which is about how many draw calls the table costs
     */
    int draw(PoseStack poseStack, MultiBufferSource buffers) {
        int pieces = 0;
        PoseStack.Pose place = poseStack.last();
        for (Map.Entry<ResourceLocation, Sheet> sheet : cut.entrySet()) {
            pieces += sheet.getValue().draw(place, buffers, RenderType.entityCutout(sheet.getKey()));
        }
        pieces += drawMarkings(place, buffers);
        Font font = Minecraft.getInstance().font;
        for (int index = 0; index < lines; index++) {
            Line line = writing.get(index);
            font.drawInBatch(line.words, line.x, line.y, line.color, false,
                    line.placed.set(place.pose()).mul(line.pose), buffers, Font.DisplayMode.NORMAL, 0, line.light);
        }
        return pieces + (lines > 0 ? 1 : 0);
    }

    /**
     * The markings, in the order they were laid down.
     * <p>Drawn here and now where the game's own buffers would sort them first, by how far off each is: they lie a
     * hair apart, one over another, so which is nearer depends on where the table is seen from, and a mat's felt
     * came out over the buttons printed on it from one side of the room. Whatever was drawn before them is let go
     * first, so none of it is drawn over them. Buffers that are not the game's own - a shader pack's, a renderer
     * that takes the lot down first - are left to do it their way.
     */
    private int drawMarkings(PoseStack.Pose place, MultiBufferSource buffers) {
        RenderType type = RenderType.debugQuads();
        if (markings.isEmpty()) {
            return 0;
        }
        if (buffers.getClass() != MultiBufferSource.BufferSource.class) {
            return markings.draw(place, buffers, type);
        }
        ((MultiBufferSource.BufferSource) buffers).endLastBatch();
        long since = RenderProbe.start();
        BufferBuilder builder = new BufferBuilder(MARKINGS_MEMORY, type.mode(), type.format());
        markings.layInto(place, builder);
        MeshData mesh = builder.build();
        if (mesh != null) {
            type.draw(mesh);
        }
        RenderProbe.lap("mini.flush", since);
        return 1;
    }

    /** Kept, because a table is drawn every frame it is in sight and asking for this again each time costs. */
    private static final ByteBufferBuilder MARKINGS_MEMORY = new ByteBufferBuilder(64 * 1024);

    /** One line of writing, and how it lies. */
    private static final class Line {
        private final Matrix4f pose = new Matrix4f();
        private final Matrix4f placed = new Matrix4f();
        private FormattedCharSequence words;
        private float x;
        private float y;
        private int color;
        private int light;
    }

    /** Corners, laid into the game's buffers as one piece. */
    private static final class Sheet extends Corners {

        private Sheet(boolean pictured) {
            super(pictured);
        }

        private int draw(PoseStack.Pose place, MultiBufferSource buffers, RenderType type) {
            if (isEmpty()) {
                return 0;
            }
            long since = RenderProbe.start();
            layInto(place, buffers.getBuffer(type));
            RenderProbe.lap("mini.flush", since);
            return 1;
        }
    }
}
