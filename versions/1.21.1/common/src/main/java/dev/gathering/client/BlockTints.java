package dev.gathering.client;

import dev.gathering.block.FurnitureDye;
import dev.gathering.block.TrophyBlockEntity;
import dev.gathering.item.GatheringContent;
import dev.gathering.item.TrophyComponent;
import dev.gathering.registry.Registered;
import java.util.function.BiConsumer;
import net.minecraft.client.color.block.BlockColor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What color the parts of a block that take one are drawn: cloth that was dyed, felt, a trophy's metal.
 * <p>One list that both loaders read, as in the newer game, given the way 1.21.1 asks.
 */
public final class BlockTints {

    private BlockTints() {
    }

    /** Every block that takes a color, with what says which. */
    public static void forEach(BiConsumer<BlockColor, Block> tinted) {
        for (Registered<Block> dyed : GatheringContent.everyDyedBlock()) {
            tinted.accept((state, level, pos, tint) -> FurnitureDye.tint(state, tint), dyed.get());
        }
        for (Registered<Block> table : GatheringContent.tables()) {
            tinted.accept(TableColors::tintOf, table.get());
        }
        tinted.accept(BlockTints::trophy, GatheringContent.TROPHY_BLOCK.get());
    }

    /**
     * What color to draw a placed trophy.
     * <p>The same rule the item uses, reading the same engraving from the block entity instead of
     * from the stack. A trophy with nothing behind it - the block in a creative preview, or a
     * moment before its entity has arrived on the client - is the blank cup's color rather than
     * white, because white through a gray texture is a cup made of nothing.
     */
    private static int trophy(BlockState state, BlockAndTintGetter level, BlockPos pos, int layer) {
        TrophyComponent won = level == null || pos == null ? null
                : level.getBlockEntity(pos) instanceof TrophyBlockEntity trophy
                        ? trophy.engraved()
                        : null;
        return (won == null ? TrophyComponent.BLANK.tint() : won.tint()) | 0xFF000000;
    }
}
