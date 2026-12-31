package dev.gathering.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.gathering.block.TableBlockEntity;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.jspecify.annotations.Nullable;

/**
 * How the game has a table drawn: when it asks what a table looks like, and when it wants it.
 * <p>What a table looks like is {@link TableMiniatureRenderer}'s, which writes it down in a {@link TableDrawing}.
 * This is the part of drawing one that changes with the game, so 1.21.1 has its own copy of this file.
 * <p>Client-only.
 */
abstract class TableBlockRenderer
        implements BlockEntityRenderer<TableBlockEntity, TableBlockRenderer.Shown> {

    /** The table's board, written down; or null when no game this client knows of is being played on it. */
    protected abstract @Nullable TableDrawing boardOf(TableBlockEntity table, int packedLight);

    /** What floats over a tournament table: its number, who is playing and the time left; or nothing just now. */
    protected abstract List<Component> eventLabel(TableBlockEntity table, boolean inTheWorld);

    /** A table as it looks this frame: its board, if one is being played on it, and the label over it. */
    public static class Shown extends BlockEntityRenderState {

        private @Nullable TableDrawing board;

        private List<Component> label = List.of();

        /** Whether the label is turned to whoever is looking, rather than facing north as a scene in a book is set. */
        private boolean labelFacesTheCamera;
    }

    @Override
    public Shown createRenderState() {
        return new Shown();
    }

    /**
     * Works out the whole table and writes it down, so that drawing it is handing over what was written.
     * <p>Here rather than when it is drawn because everything the board is worked out from - the game this client
     * was last sent, the card under the cursor, what is in the air - belongs to the game thread's half of the
     * frame, and the drawing half may be handed the same table twice.
     */
    @Override
    public void extractRenderState(TableBlockEntity table, Shown shown, float partialTick, Vec3 camera,
            ModelFeatureRenderer.@Nullable CrumblingOverlay breaking) {
        BlockEntityRenderer.super.extractRenderState(table, shown, partialTick, camera, breaking);
        // Measured: how long, and how much garbage. See RenderProbe.
        long since = RenderProbe.start();
        long allocated = RenderProbe.allocated();
        boolean inTheWorld = table.getLevel() == net.minecraft.client.Minecraft.getInstance().level;
        shown.label = table.eventTable() > 0 ? eventLabel(table, inTheWorld) : List.of();
        shown.labelFacesTheCamera = inTheWorld;
        // A table drawn somewhere other than the world being played - a scene in a book, a preview of something
        // being built. What is known about tables is known by position in that world, so there it would be some
        // real table's game drawn on a stranger, and the camera kept for the picker would be one the world was
        // never seen from.
        shown.board = inTheWorld ? boardOf(table, shown.lightCoords) : null;
        RenderProbe.lap("mini", since);
        RenderProbe.allocatedSince("mini", allocated);
    }

    @Override
    public void submit(Shown shown, PoseStack poseStack, SubmitNodeCollector nodes, CameraRenderState camera) {
        if (shown.board != null) {
            RenderProbe.count("mini.batches", shown.board.submit(poseStack, nodes));
        }
        if (shown.label.isEmpty()) {
            return;
        }
        if (shown.labelFacesTheCamera) {
            FloatingLabel.submit(poseStack, nodes, shown.label, shown.blockPos, 1.0, 2.4, 1.0, camera);
        } else {
            FloatingLabel.submit(poseStack, nodes, shown.label, 1.0, 2.4, 1.0, FACING_NORTH);
        }
    }

    private static final Quaternionfc FACING_NORTH = new Quaternionf().rotationY((float) Math.PI);
}
