package dev.gathering.neoforge.mixin;

import dev.gathering.client.TableCameraView;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Leaves the players out while the camera is over a table.
 * <p>The second and last thing in this mod that reaches into the game's own code, and here
 * for the same reason the camera hook is: the eye sits a couple of blocks above the felt
 * looking straight down, so everybody standing around the table is between it and the board -
 * and neither loader offers a way to say "not this entity, this frame" without one of these.
 * <p>Deliberately the smallest thing that could work: it asks one question at the top of one
 * method and does nothing at all if the answer is no. What it should do lives in
 * {@link TableCameraView#hides}, so this and the other loader's copy cannot disagree.
 */
@Mixin(LevelExtractor.class)
public abstract class EntityRenderMixin {

    // Optional (require = 0): if another mod has changed this vanilla method so the hook cannot find its place,
    // the game still starts and only this one behavior is lost - never a crash at launch for somebody's pack.
    @Inject(method = "isEntityVisible", at = @At("HEAD"), cancellable = true, require = 0)
    private void gathering$outOfTheWay(
            Entity entity, Frustum frustum, double camX, double camY, double camZ, float partialTicks,
            long chunkFadeDuration, CallbackInfoReturnable<Boolean> visible) {
        if (TableCameraView.hides(entity)) {
            visible.setReturnValue(false);
        }
    }
}
