package dev.gathering.client;

import dev.gathering.core.ui.TableTop;
import java.util.Optional;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * What the mouse is pointing at, once the table is a thing in the world.
 * <p>On the seated screen the cursor was already in the same space as the felt. Playing on the
 * block means it is not: the pointer is a position on a window and the table is a plane in a
 * world, and getting from one to the other means running the game's own camera backwards.
 * <p><b>The matrices are the ones the game actually drew with, captured while it drew.</b>
 * Rebuilding them from the field of view instead is the obvious approach and it is wrong in a
 * way that would be very hard to find: the effective field of view is not the setting, it is
 * the setting through a private method, a sprint modifier, a potion, and a loader hook - so a
 * player under Speed would find every card sitting a little to one side of where they were
 * pointing, and only that player, and only sometimes. Reading the real projection costs a
 * field and cannot drift.
 * <p>Client-only.
 */
public final class TablePointer {

    /** Last frame's projection, including whatever the game had folded into it. */
    private static final Matrix4f projection = new Matrix4f();

    /** The projection the world was last drawn with, once it has been: see {@link #drawnWith}. */
    private static final Matrix4f drawn = new Matrix4f();
    private static boolean drawnOnce;

    /** Two depths on the line under the cursor, as the game counts them: see {@link #at}. */
    private static final float NEAREST = 1f;
    private static final float FARTHER = 0.01f;

    private static Vec3 eye = Vec3.ZERO;
    private static final Matrix4f view = new Matrix4f();
    private static boolean ready;

    private TablePointer() {
    }

    /**
     * Told by the loaders' hook what the world is being drawn with, at the moment it is.
     * <p>The camera has a projection of its own that is worked out sooner, and it is not this one: the game
     * leans it when the player is hurt, rocks it with their step and bends it when they are sick, all while
     * drawing. A table played at while nauseous would be pointed at in the wrong place.
     */
    public static void drawnWith(Matrix4fc projectionMatrix) {
        drawn.set(projectionMatrix);
        drawnOnce = true;
    }

    /**
     * Remembers where this frame is seen from, and through what.
     * <p>Called from the thing that draws the board, when it takes down what there is to draw: the camera
     * has settled for the frame by then, and it is the camera the drawing will use. What it is drawn
     * <em>with</em> is only known once it is drawn, so that half is the last frame's - as is everything
     * a mouse is pointing at - and the camera's own on the first frame, when there is no last one.
     */
    public static void capture(Camera camera) {
        projection.set(drawnOnce ? drawn : Minecraft.getInstance().gameRenderer.gameRenderState()
                .levelRenderState.cameraRenderState.projectionMatrix);
        camera.getViewRotationMatrix(view);
        eye = camera.position();
        ready = true;
    }

    /**
     * How many blocks of table one block of eye height shows, top to bottom of the window.
     * <p>Read off the projection the game actually drew with, for the same reason the picker
     * is: the effective field of view is the setting through a private method, a sprint
     * modifier, a potion and a loader hook, and a camera that framed the table from the
     * setting alone would frame it wrongly for exactly the players whose view is not the
     * default one. Empty until a frame has been drawn, which is the first frame of the view,
     * and while the flat board leaves the world undrawn behind it: a frame drawn before the
     * window changed shape, or before a sprint's wider view had settled, would frame the
     * block for a view that is gone.
     */
    public static java.util.OptionalDouble verticalSpread() {
        // A perspective projection's m11 is 1 / tan(half the vertical angle), so twice its
        // reciprocal is the height of what is visible one unit in front of the eye.
        return ready && projection.m11() > 0
                ? java.util.OptionalDouble.of(2.0 / projection.m11())
                : java.util.OptionalDouble.empty();
    }

    /**
     * How much wider than tall the drawn frame is, by the same reading.
     * <p>The window's own ratio in every ordinary case, and read from the projection anyway
     * so that the two halves of a framing decision come from one place.
     */
    public static java.util.OptionalDouble aspect() {
        return ready && projection.m00() > 0
                ? java.util.OptionalDouble.of(projection.m11() / (double) projection.m00())
                : java.util.OptionalDouble.empty();
    }

    /**
     * Where a place on the felt lands on the window, which is the picker run forwards.
     * <p>The one way to ask how big the in-world board is actually drawn. Everything else
     * about it is measured in surface units, which say where a mat is on the felt and nothing
     * at all about whether a player can read it - and "the board on the block is smaller than
     * the same board on the screen" is a complaint about pixels.
     * <p>In GUI coordinates, the same ones a mouse arrives in, so a caller can compare what
     * it gets back against a rectangle on the seated board without converting anything.
     * Empty when the point is behind the eye or no frame has been drawn yet.
     */
    public static Optional<double[]> onScreen(TableTop top, double surfaceX, double surfaceY) {
        if (!ready) {
            return Optional.empty();
        }
        Minecraft client = Minecraft.getInstance();
        int width = Math.max(1, client.getWindow().getGuiScaledWidth());
        int height = Math.max(1, client.getWindow().getGuiScaledHeight());

        Matrix4f viewProjection = new Matrix4f(projection).mul(view);
        // Where that place on the felt is in the world - the surface's coordinates are the table's
        // own, which a moving structure carries somewhere else - and then camera-relative,
        // because that is the space the world was drawn in.
        double[] onTheTable = top.inTheWorld(top.worldX(surfaceX), top.worldZ(surfaceY));
        net.minecraft.world.phys.Vec3 inWorld = dev.gathering.platform.WorldSpace.get().toWorld(client.level,
                new net.minecraft.world.phys.Vec3(onTheTable[0], top.topY(), onTheTable[1]));
        Vector4f point = viewProjection.transform(new Vector4f(
                (float) (inWorld.x - eye.x),
                (float) (inWorld.y - eye.y),
                (float) (inWorld.z - eye.z), 1f));
        // Its w is how far in front of the eye it is, whichever way the game counts depth.
        if (point.w() <= Camera.PROJECTION_Z_NEAR) {
            return Optional.empty();
        }
        // From minus one to one across the window into GUI units, counting down the screen.
        return Optional.of(new double[] {
                (point.x() / point.w() + 1f) / 2f * width,
                (1f - point.y() / point.w()) / 2f * height});
    }

    /**
     * Forgotten when the view closes, and on every frame the world is left undrawn behind the
     * flat board, so a stale frame can never answer for a live one.
     */
    public static void forget() {
        ready = false;
        drawnOnce = false;
    }

    /**
     * Where a point on the screen meets a table's surface, if it meets it.
     * <p>Mouse coordinates are the GUI's, which are the window's divided by the GUI scale, so
     * they are turned into a fraction of the screen first and used as that. Mixing the two is how a
     * picker ends up right at one GUI scale and off at every other.
     */
    public static Optional<TableTop.Spot> at(TableTop top, double mouseX, double mouseY) {
        if (!ready) {
            return Optional.empty();
        }
        Minecraft client = Minecraft.getInstance();
        int width = Math.max(1, client.getWindow().getGuiScaledWidth());
        int height = Math.max(1, client.getWindow().getGuiScaledHeight());

        Matrix4f seen = new Matrix4f(projection).mul(view).invert();
        // From minus one to one across the window, and counting up it where the GUI counts down.
        float across = (float) (mouseX / width * 2.0 - 1.0);
        float up = (float) (1.0 - mouseY / height * 2.0);
        // Two places on the line under the cursor. The game counts depth from one at the eye down to
        // nothing far away, so these are the nearest that can be seen and a few blocks beyond it.
        Vector3f from = seen.transformProject(new Vector3f(across, up, NEAREST));
        Vector3f along = seen.transformProject(new Vector3f(across, up, FARTHER)).sub(from);

        // Camera-relative, because that is how the world was drawn; the eye puts it back. Then into
        // the table's own coordinates, where its surface is described - the same place in the world
        // for a table standing still, and the only way to hit one on an airship. See WorldSpace.
        var space = dev.gathering.platform.WorldSpace.get();
        net.minecraft.core.BlockPos anchor = net.minecraft.core.BlockPos.containing(
                top.worldX(0.0), top.topY() - 0.5, top.worldZ(0.0));
        net.minecraft.world.phys.Vec3 origin = space.toLocalOf(client.level, anchor,
                new net.minecraft.world.phys.Vec3(eye.x + from.x(), eye.y + from.y(), eye.z + from.z()));
        net.minecraft.world.phys.Vec3 direction = space.directionToLocalOf(client.level, anchor,
                new net.minecraft.world.phys.Vec3(along.x(), along.y(), along.z()));
        return top.hit(origin.x, origin.y, origin.z, direction.x, direction.y, direction.z);
    }
}
