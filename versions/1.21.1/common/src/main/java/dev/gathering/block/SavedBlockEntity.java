package dev.gathering.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A block entity that is saved as a tag, which is how 1.21.1 saves one.
 * <p>The newer copy of this file says what each of these is for.
 */
public abstract class SavedBlockEntity extends BlockEntity {

    protected SavedBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    protected abstract void read(CompoundTag tag, HolderLookup.Provider registries);

    protected abstract void write(CompoundTag tag, HolderLookup.Provider registries);

    /** Called by {@link OlderBlocks#gone}: 1.21.1 tells the block it is going, not the block entity. */
    protected void goingAway(BlockPos pos, BlockState state) {
    }

    public final void keepIn(ItemStack stack, HolderLookup.Provider registries) {
        saveToItem(stack, registries);
    }

    @Override
    protected final void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        read(tag, registries);
    }

    @Override
    protected final void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        write(tag, registries);
    }
}
