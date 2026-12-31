package dev.gathering.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Arrays;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Corners, written down as they are drawn and drawn again from what was written down.
 * <p>Takes them the way the game's own buffers do, so what lays them does not know the difference.
 */
class Corners implements VertexConsumer {

    /** Across, up and along; where in the picture; and which way it faces: eight numbers a corner. */
    private static final int STRIDE = 8;

    /** Whether these are pieces of a picture, lit and facing somewhere, or flat color alone. */
    private final boolean pictured;
    private final Vector3f moved = new Vector3f();
    private float[] corners = new float[STRIDE * 64];
    private int[] colors = new int[64];
    private int[] lights = new int[64];
    private int count;

    Corners(boolean pictured) {
        this.pictured = pictured;
    }

    final void clear() {
        count = 0;
    }

    final boolean isEmpty() {
        return count == 0;
    }

    /** Lays every corner into this, moved to where the pose puts them. */
    final void layInto(PoseStack.Pose pose, VertexConsumer into) {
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

    // Asked of a buffer by a newer Minecraft and not by 1.21.1, so neither says that it overrides anything.
    public VertexConsumer setUv3(float u, float v) {
        return this;
    }

    public VertexConsumer setLineWidth(float width) {
        return this;
    }
}
