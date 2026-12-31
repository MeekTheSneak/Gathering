package dev.gathering.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.MapCodec;
import java.util.function.Consumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3fc;

/**
 * The pack item's renderer, in vanilla terms so both loaders can reach it.
 * <p>The same shape as the card renderer next door, for the same reason: a {@code SpecialModelRenderer} is
 * a Minecraft class rather than a loader one, so each loader only says what it is called and
 * {@code assets/gathering/items/pack.json} names it.
 * <p>Nothing about the stack is kept but how it looks: see {@link PackFaceRenderer.Look}.
 * <p>Client-only.
 */
public final class PackItemRenderer implements SpecialModelRenderer<PackFaceRenderer.Look> {

    @Override
    public PackFaceRenderer.Look extractArgument(ItemStack stack) {
        return PackFaceRenderer.lookOf(stack);
    }

    @Override
    public void submit(PackFaceRenderer.Look look, PoseStack poseStack, SubmitNodeCollector nodes,
            int packedLight, int packedOverlay, boolean glint, int outline) {
        PackFaceRenderer.submit(look, poseStack, nodes, packedLight, outline);
    }

    @Override
    public void getExtents(Consumer<Vector3fc> corners) {
        PackFaceRenderer.extents(corners);
    }

    /** What an item's definition names to be drawn by this. It has no settings, so it is the name alone. */
    public record Unbaked() implements SpecialModelRenderer.Unbaked<PackFaceRenderer.Look> {

        public static final MapCodec<Unbaked> CODEC = MapCodec.unit(new Unbaked());

        @Override
        public SpecialModelRenderer<PackFaceRenderer.Look> bake(SpecialModelRenderer.BakingContext context) {
            return new PackItemRenderer();
        }

        @Override
        public MapCodec<Unbaked> type() {
            return CODEC;
        }
    }
}
