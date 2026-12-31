package dev.gathering.client;

import dev.gathering.block.FurnitureDye;
import dev.gathering.block.TrophyBlockEntity;
import dev.gathering.item.GatheringContent;
import dev.gathering.item.TrophyComponent;
import dev.gathering.registry.Registered;
import java.util.Set;
import java.util.function.BiConsumer;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * What color the parts of a block that take one are drawn: cloth that was dyed, felt, a trophy's metal.
 * <p>One texture each, tinted, so both loaders have to be told what tints what. One list here that both read:
 * written out on each, it was how the ten wooden shop counters came to have a dye nothing drew, and a block left
 * off it keeps its undyed texture forever with no error to say why.
 */
public final class BlockTints {

    /** The game reads a tint's opacity too, and one that says nothing about it is one that is not there. */
    private static final int SOLID = 0xFF000000;

    private BlockTints() {
    }

    /** Every block that takes a color, with what says which. A model's first tint is the only one any of them has. */
    public static void forEach(BiConsumer<BlockTintSource, Block> tinted) {
        for (Registered<Block> dyed : GatheringContent.everyDyedBlock()) {
            tinted.accept(CLOTH, dyed.get());
        }
        for (Registered<Block> table : GatheringContent.tables()) {
            tinted.accept(FELT, table.get());
        }
        tinted.accept(TROPHY, GatheringContent.TROPHY_BLOCK.get());
    }

    private static final BlockTintSource CLOTH = new BlockTintSource() {
        @Override
        public int color(BlockState state) {
            return SOLID | FurnitureDye.tint(state, 0);
        }

        /** Said so that dyeing a chair redraws it: two states that name none of what differs are drawn as one. */
        @Override
        public Set<Property<?>> relevantProperties() {
            return Set.of(FurnitureDye.FELT);
        }
    };

    private static final BlockTintSource FELT = new BlockTintSource() {
        @Override
        public int color(BlockState state) {
            return SOLID | TableColors.UNDYED;
        }

        @Override
        public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
            return SOLID | TableColors.feltAt(level, pos);
        }
    };

    /**
     * What color to draw a placed trophy.
     * <p>The same rule the item uses, reading the same engraving from the block entity instead of
     * from the stack. A trophy with nothing behind it - the block in a creative preview, or a
     * moment before its entity has arrived on the client - is the blank cup's color rather than
     * white, because white through a gray texture is a cup made of nothing.
     */
    private static final BlockTintSource TROPHY = new BlockTintSource() {
        @Override
        public int color(BlockState state) {
            return SOLID | TrophyComponent.BLANK.tint();
        }

        @Override
        public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
            TrophyComponent won = level.getBlockEntity(pos) instanceof TrophyBlockEntity trophy
                    ? trophy.engraved()
                    : null;
            return SOLID | (won == null ? TrophyComponent.BLANK.tint() : won.tint());
        }
    };
}
