package dev.gathering.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.gathering.block.DisplayCaseBlockEntity;
import dev.gathering.core.ui.DisplayCaseRow;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The card in a display case, standing up in the world.
 * <p>Drawn through the same code a card in the hand goes through, so a card in a case is the card the
 * player would see if they were holding it - art, sleeve, foil sheen and all - rather than a second
 * drawing of a card that would drift from the first.
 * <p>The block's model is the glass and the frame; this is only what is inside it. Nothing is drawn for
 * an empty case, which is what an empty case looks like.
 * <p>Client-only.
 */
public final class DisplayCaseRenderer
        implements BlockEntityRenderer<DisplayCaseBlockEntity, DisplayCaseRenderer.Showing> {

    /** The middle of the block, and the height a card's own middle sits at. */
    private static final float MIDDLE = 0.5f;
    private static final float STANDS_AT = 0.6875f;

    /**
     * How far the cards lean, in degrees.
     * <p>Tipped so the printed face turns <em>upward</em>, toward somebody standing over the case - which
     * is what a case at counter height is for. They leaned the other way, showing their tops to the
     * ceiling and their faces to the floor, and not far enough to read either.
     */
    private static final float LEANS = -34f;

    public DisplayCaseRenderer(BlockEntityRendererProvider.Context context) {
    }

    /** The cards in the case as they look this frame, and which way the case faces. */
    public static final class Showing extends BlockEntityRenderState {

        private final List<CardFaceRenderer.Look> cards = new ArrayList<>();
        private Direction facing = Direction.SOUTH;
    }

    @Override
    public Showing createRenderState() {
        return new Showing();
    }

    @Override
    public void extractRenderState(DisplayCaseBlockEntity display, Showing showing, float partialTick, Vec3 camera,
            ModelFeatureRenderer.@Nullable CrumblingOverlay breaking) {
        BlockEntityRenderer.super.extractRenderState(display, showing, partialTick, camera, breaking);
        showing.cards.clear();
        for (ItemStack card : display.asStacks()) {
            showing.cards.add(CardFaceRenderer.lookOf(card));
        }
        showing.facing = display.getBlockState().getValueOrElse(HorizontalDirectionalBlock.FACING, Direction.SOUTH);
    }

    @Override
    public void submit(Showing showing, PoseStack poseStack, SubmitNodeCollector nodes, CameraRenderState camera) {
        int howMany = showing.cards.size();
        for (int at = 0; at < howMany; at++) {
            poseStack.pushPose();
            poseStack.translate(MIDDLE, STANDS_AT, MIDDLE);
            // The cards face the way the case does. A card drawn facing north in a case facing south is a
            // case a player has to walk round the back of to read.
            poseStack.rotateDegrees(Axis.YP, -showing.facing.toYRot());
            // Spaced by DisplayCaseRow, which checks they fit inside the glass without touching.
            poseStack.translate(DisplayCaseRow.offsetOf(at, howMany), 0f, 0f);
            poseStack.rotateDegrees(Axis.XP, LEANS);
            poseStack.scale(DisplayCaseRow.TALL, DisplayCaseRow.TALL, DisplayCaseRow.TALL);
            // The card renderer draws in a one-by-one space with its origin at a corner, and centers
            // itself within it; undo the centering it is about to do.
            poseStack.translate(-0.5f, -0.5f, -0.5f);
            CardFaceRenderer.submit(showing.cards.get(at), poseStack, nodes, showing.lightCoords);
            poseStack.popPose();
        }
    }

    /** Seen from as far away as any other block: a case across a room is the point of a case. */
    @Override
    public int getViewDistance() {
        return 96;
    }
}
