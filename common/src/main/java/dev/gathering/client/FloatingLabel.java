package dev.gathering.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.gathering.core.ui.LabelStandoff;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionfc;

/**
 * Lines of text floating over a block, turned to face whoever is looking: a tournament table's
 * number, a Scorekeeper's Desk's tournament. The first line is the heading, in gold.
 * <p>Text rather than a sprite, so it needs no artwork, and one way of drawing it so the labels
 * in a hall read as one set.
 */
public final class FloatingLabel {

    private static final int HEADING = 0xFFE0B15A;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int BACKING = 0x40000000;

    /** After everything a table draws, its writing included, so a label is over the board it floats above. */
    private static final int BACKING_PLACE = 2;

    private FloatingLabel() {
    }

    /**
     * Draws the lines centered on a point over a block, facing the camera.
     * <p>The point is given in the block's own coordinates and the block's position beside it,
     * because where the writing ends up depends on where it is being read from: walk into the
     * block and the writing is kept at arm's length rather than pressed against the reader's
     * face, where a line of it is four windows wide and only the middle of it is on the
     * screen. See {@link dev.gathering.core.ui.LabelStandoff}.
     */
    public static void submit(PoseStack poseStack, SubmitNodeCollector nodes, List<Component> lines,
            BlockPos origin, double x, double y, double z, CameraRenderState camera) {
        LabelStandoff.Spot anchor = new LabelStandoff.Spot(
                origin.getX() + x, origin.getY() + y, origin.getZ() + z);
        Vec3 eye = camera.pos;
        LabelStandoff.Spot drawn = LabelStandoff.keptBack(
                anchor, new LabelStandoff.Spot(eye.x, eye.y, eye.z));
        submit(poseStack, nodes, lines,
                drawn.x() - origin.getX(), drawn.y() - origin.getY(), drawn.z() - origin.getZ(),
                camera.orientation);
    }

    /** The same, turned a fixed way rather than to the camera. */
    public static void submit(PoseStack poseStack, SubmitNodeCollector nodes, List<Component> lines,
            double x, double y, double z, Quaternionfc turned) {
        Font font = Minecraft.getInstance().font;
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        poseStack.rotate(turned);
        // The one scale, from the one place that knows it: the standoff and the culling box
        // are both worked out in font pixels, and a scale written twice is a scale that drifts.
        float perPixel = (float) LabelStandoff.PER_PIXEL;
        poseStack.scale(perPixel, -perPixel, perPixel);
        for (int index = 0; index < lines.size(); index++) {
            Component line = lines.get(index);
            float left = -font.width(line) / 2f;
            // The backing first and the words over it, a place later in the order things are drawn in.
            // In one pass the letters and their backing share a depth, and turned to face the
            // camera half of each line lost to the backing.
            //
            // Both passes see through whatever is in front of them. A label is a flat sheet
            // turned to face the reader, so the nearer they stand the more of the room that
            // sheet cuts through: the desk under it, the table beside it, the wall behind
            // them. Depth-tested, every block it passes through takes a bite out of the
            // writing, which is the reported "portions of the display phase out of existence"
            // - and the bites are worst exactly where somebody is close enough to be reading
            // it. Through the wall is the lesser of the two: this is a label for finding a
            // table across a hall, and a name that can be read from the next room is what it
            // is for.
            FormattedCharSequence words = line.getVisualOrderText();
            float down = index * LabelStandoff.LINE_PIXELS;
            nodes.order(BACKING_PLACE).submitText(poseStack, left, down, words, false, Font.DisplayMode.SEE_THROUGH,
                    LightCoordsUtil.FULL_BRIGHT, 0x00FFFFFF, BACKING, 0);
            nodes.order(BACKING_PLACE + 1).submitText(poseStack, left, down, words, false, Font.DisplayMode.SEE_THROUGH,
                    LightCoordsUtil.FULL_BRIGHT, index == 0 ? HEADING : TEXT, 0, 0);
        }
        poseStack.popPose();
    }
}
