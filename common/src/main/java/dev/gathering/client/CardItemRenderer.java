package dev.gathering.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.MapCodec;
import java.util.function.Consumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3fc;

/**
 * The card item's renderer, in vanilla terms so both loaders can reach it.
 * <p>A {@code SpecialModelRenderer} is a Minecraft class rather than a loader one, which is why this can
 * live in common: each loader only says what it is called, and {@code assets/gathering/items/card.json}
 * names it.
 * <p>Nothing about the stack is kept but how it looks: see {@link CardFaceRenderer.Look}.
 * <p>Client-only.
 */
public final class CardItemRenderer implements SpecialModelRenderer<CardFaceRenderer.Look> {

    @Override
    public CardFaceRenderer.Look extractArgument(ItemStack stack) {
        return CardFaceRenderer.lookOf(stack);
    }

    @Override
    public void submit(CardFaceRenderer.Look look, PoseStack poseStack, SubmitNodeCollector nodes,
            int packedLight, int packedOverlay, boolean glint, int outline) {
        CardFaceRenderer.submit(look, poseStack, nodes, packedLight, outline);
    }

    @Override
    public void getExtents(Consumer<Vector3fc> corners) {
        CardFaceRenderer.extents(corners);
    }

    /** What an item's definition names to be drawn by this. It has no settings, so it is the name alone. */
    public record Unbaked() implements SpecialModelRenderer.Unbaked<CardFaceRenderer.Look> {

        public static final MapCodec<Unbaked> CODEC = MapCodec.unit(new Unbaked());

        @Override
        public SpecialModelRenderer<CardFaceRenderer.Look> bake(SpecialModelRenderer.BakingContext context) {
            return new CardItemRenderer();
        }

        @Override
        public MapCodec<Unbaked> type() {
            return CODEC;
        }
    }
}
