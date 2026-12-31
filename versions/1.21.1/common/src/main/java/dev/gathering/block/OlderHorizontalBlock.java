package dev.gathering.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** A block with a front, as 1.21.1 knows one. See {@link OlderBlocks}. */
abstract class OlderHorizontalBlock extends HorizontalDirectionalBlock implements OlderBlocks.Newer {

    protected OlderHorizontalBlock(Properties properties) {
        super(properties);
    }

    /** Asked for by the game's own list of block kinds and by nothing that reads one back. */
    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return MapCodec.unit(this);
    }

    @Override
    protected final ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        return OlderBlocks.used(usedWith(stack, state, level, pos, player, hand, hit));
    }

    @Override
    public InteractionResult usedWith(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        return InteractionResult.PASS;
    }

    @Override
    protected final void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        OlderBlocks.gone(this, state, level, pos, now, moved,
                () -> super.onRemove(state, level, pos, now, moved));
    }

    @Override
    public void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
    }

    @Override
    protected final BlockState updateShape(BlockState state, Direction towards, BlockState neighbor,
            LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return updateShape(state, level, level, pos, towards, neighborPos, neighbor, level.getRandom());
    }

    @Override
    public BlockState updateShape(BlockState state, LevelReader level, LevelAccessor ticks, BlockPos pos,
            Direction towards, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        return super.updateShape(state, towards, neighbor, ticks, pos, neighborPos);
    }

    /** The newer game asks a block that is turned to the side of it that is read; 1.21.1 only asks it. */
    @Override
    protected final int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return getAnalogOutputSignal(state, level, pos, null);
    }

    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return super.getAnalogOutputSignal(state, level, pos);
    }

    @Override
    public final ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return getCloneItemStack(level, pos, state, false);
    }

    protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
        return super.getCloneItemStack(level, pos, state);
    }
}
