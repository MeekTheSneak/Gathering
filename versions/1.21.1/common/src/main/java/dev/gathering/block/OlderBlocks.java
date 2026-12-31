package dev.gathering.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.util.RandomSource;

/**
 * What the blocks here are asked by a newer Minecraft, put to them by 1.21.1.
 * <p>The blocks are written once, in the newer game's shape. Between that and 1.21.1 stand two classes, one for
 * each kind of block the mod's are made from, and what they have in common is here.
 */
final class OlderBlocks {

    private OlderBlocks() {
    }

    /** The methods of a newer block that 1.21.1 has no such call for. */
    interface Newer {

        InteractionResult usedWith(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                InteractionHand hand, BlockHitResult hit);

        void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved);

        BlockState updateShape(BlockState state, LevelReader level, LevelAccessor ticks, BlockPos pos,
                Direction towards, BlockPos neighborPos, BlockState neighbor, RandomSource random);
    }

    /**
     * What using an item on a block comes to. Passing is the newer game's "try it with an empty hand": the
     * rules those files are read through turn the one into the other.
     */
    static ItemInteractionResult used(InteractionResult result) {
        return switch (result) {
            case PASS -> ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            case FAIL -> ItemInteractionResult.FAIL;
            case CONSUME, CONSUME_PARTIAL -> ItemInteractionResult.CONSUME;
            case SUCCESS, SUCCESS_NO_ITEM_USED -> ItemInteractionResult.SUCCESS;
        };
    }

    /**
     * The block at a place is another one now, in the order the newer game says so: first what was saved there,
     * while it is there to be asked, then what stands around it.
     *
     * @param after 1.21.1's own part, which takes the block entity away
     */
    static void gone(Newer block, BlockState state, Level level, BlockPos pos, BlockState now, boolean moved,
            Runnable after) {
        if (state.is(now.getBlock()) || !(level instanceof ServerLevel server)) {
            after.run();
            return;
        }
        if (level.getBlockEntity(pos) instanceof SavedBlockEntity saved) {
            saved.goingAway(pos, state);
        }
        after.run();
        block.affectNeighborsAfterRemoval(state, server, pos, moved);
    }
}
