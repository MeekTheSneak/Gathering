package dev.gathering.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.gathering.block.TableBlockEntity;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * How 1.21.1 has a table drawn: all at once, when it comes to it.
 * <p>What a table looks like is {@link TableMiniatureRenderer}'s, which writes it down in a {@link TableDrawing}
 * for every version of the game.
 * <p>Client-only.
 */
abstract class TableBlockRenderer implements BlockEntityRenderer<TableBlockEntity> {

    /** The table's board, written down; or null when no game this client knows of is being played on it. */
    protected abstract @Nullable TableDrawing boardOf(TableBlockEntity table, int packedLight);

    /** What floats over a tournament table: its number, who is playing and the time left; or nothing just now. */
    protected abstract List<Component> eventLabel(TableBlockEntity table, boolean inTheWorld);

    @Override
    public void render(TableBlockEntity table, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
            int packedLight, int packedOverlay) {
        // Measured: how long, and how much garbage. See RenderProbe.
        long since = RenderProbe.start();
        long allocated = RenderProbe.allocated();
        // A table drawn somewhere other than the world being played - a Ponder scene, a Create schematic's
        // preview. What is known about tables is known by position in that world, so there it would be some real
        // table's game drawn on a stranger, and the camera kept for the picker would be one the world was never
        // seen from.
        boolean inTheWorld = table.getLevel() == net.minecraft.client.Minecraft.getInstance().level;
        TableDrawing board = inTheWorld ? boardOf(table, packedLight) : null;
        if (board != null) {
            RenderProbe.count("mini.batches", board.draw(poseStack, buffers));
        }
        // Over the board, which is why it comes after it.
        List<Component> label = table.eventTable() > 0 ? eventLabel(table, inTheWorld) : List.of();
        if (!label.isEmpty()) {
            if (inTheWorld) {
                FloatingLabel.draw(poseStack, buffers, label, table.getBlockPos(), 1.0, 2.4, 1.0);
            } else {
                // Not the player's camera there, so not turned to it: facing north, as the scene is set.
                FloatingLabel.draw(poseStack, buffers, label, 1.0, 2.4, 1.0,
                        com.mojang.math.Axis.YP.rotationDegrees(180));
            }
        }
        RenderProbe.lap("mini", since);
        RenderProbe.allocatedSince("mini", allocated);
    }
}
