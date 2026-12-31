package dev.gathering.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.gathering.block.ScorekeepersDeskBlock;
import dev.gathering.block.ScorekeepersDeskBlockEntity;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

/**
 * The tournament a Scorekeeper's Desk runs, floating over it, and where it has got to - "sign up
 * here", the round, who won - so a room with a desk in it says where to go without anybody asking.
 */
public class ScorekeepersDeskRenderer
        implements BlockEntityRenderer<ScorekeepersDeskBlockEntity, ScorekeepersDeskRenderer.Shown> {

    public ScorekeepersDeskRenderer(BlockEntityRendererProvider.Context context) {
    }

    /** What the label says this frame, or nothing where there is none, and how it is turned. */
    public static final class Shown extends BlockEntityRenderState {

        private List<Component> lines = List.of();
        /** The way the desk faces where the label is turned that way, or null where it is turned to the camera. */
        private @Nullable Direction fixed;
    }

    @Override
    public Shown createRenderState() {
        return new Shown();
    }

    @Override
    public void extractRenderState(ScorekeepersDeskBlockEntity desk, Shown shown, float partialTick, Vec3 camera,
            ModelFeatureRenderer.@Nullable CrumblingOverlay breaking) {
        BlockEntityRenderer.super.extractRenderState(desk, shown, partialTick, camera, breaking);
        shown.lines = desk.label().isShown() ? desk.linesFor(ScorekeepersDeskRenderer::lines) : List.of();
        // Somewhere other than the world being played - a scene in a book - has a camera that is not the
        // player's: turned to face the player's camera it is edge-on or backwards there, so it
        // faces the way the desk does, as a sign's words do.
        shown.fixed = desk.getLevel() == Minecraft.getInstance().level
                ? null : desk.getBlockState().getValue(ScorekeepersDeskBlock.FACING);
    }

    @Override
    public void submit(Shown shown, PoseStack poseStack, SubmitNodeCollector nodes, CameraRenderState camera) {
        if (shown.lines.isEmpty()) {
            return;
        }
        // High enough to clear a lantern put on top of the desk.
        if (shown.fixed == null) {
            FloatingLabel.submit(poseStack, nodes, shown.lines, shown.blockPos, 0.5, 2.4, 0.5, camera);
        } else {
            FloatingLabel.submit(poseStack, nodes, shown.lines, 0.5, 2.4, 0.5,
                    new Quaternionf().rotationY((float) Math.toRadians(-shown.fixed.toYRot())));
        }
    }

    /**
     * Tall and wide enough for the label over the desk, so it is not culled with the desk's own cube -
     * looking up at the label from beside the desk, or with the desk just below the window's edge.
     * <p>Sized from the writing rather than guessed at. A tournament's name is as long as its host
     * made it, and a box a block and a half across held a short one: a longer label reached outside
     * its own box, so standing where only the writing was on the screen took the whole renderer -
     * and with it the label - away. {@link dev.gathering.core.ui.LabelStandoff#reach()} is how far
     * any part of one of these can get from its block, the standoff that pulls it toward a near
     * reader included.
     * <p>Not an {@code @Override}: NeoForge's extension, which Fabric does not have - it culls by
     * chunk section. A {@code BlockEntity} parameter, as the table renderer explains: the erased
     * signature is the one that is called.
     */
    public net.minecraft.world.phys.AABB getRenderBoundingBox(net.minecraft.world.level.block.entity.BlockEntity desk) {
        double reach = dev.gathering.core.ui.LabelStandoff.reach();
        return new net.minecraft.world.phys.AABB(desk.getBlockPos())
                .expandTowards(0, 2, 0)
                .inflate(reach, reach, reach);
    }

    /** The heading and the line under it. Visible for tests and the scene. */
    public static List<Component> lines(ScorekeepersDeskBlockEntity.Label label) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(label.name()));
        String key = "label.gathering.desk." + label.phase();
        lines.add(switch (label.phase()) {
            case "swiss" -> Component.translatable(key, label.round(), label.rounds());
            case "finished" -> label.winner().isEmpty()
                    ? Component.translatable("label.gathering.desk.over")
                    : Component.translatable(key, label.winner());
            default -> Component.translatable(key);
        });
        return lines;
    }
}
