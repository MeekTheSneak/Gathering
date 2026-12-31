package dev.gathering.neoforge.mixin;

import dev.gathering.client.TablePointer;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Tells the board's pointer what the world is drawn with.
 * <p>Which card a cursor is over is worked out by running the game's own projection backwards, and the one it
 * draws with is made while it draws, out of the camera's and whatever is swaying the player - hurt, walking,
 * sick - and kept nowhere. This reads it on its way past and changes nothing: see
 * {@link TablePointer#drawnWith}, which is this and the other loader's copy's both.
 */
@Mixin(GameRenderer.class)
public abstract class ProjectionMixin {

    // Optional (require = 0): if another mod has changed this vanilla method so the hook cannot find its place,
    // the game still starts and the pointer goes by the camera's own projection, which is the same one except
    // while the player is hurt, walking or sick.
    @ModifyArg(method = "renderLevel", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)"
                    + "Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"), require = 0)
    private Matrix4f gathering$whatTheWorldIsDrawnWith(Matrix4f projection) {
        TablePointer.drawnWith(projection);
        return projection;
    }
}
