package dev.gathering.block;

import dev.gathering.server.SavedTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * A block entity that is saved as a tag.
 * <p>How the game asks a block entity to save itself has changed from one Minecraft to the next, and the tags
 * these write must not: a table saved before an update has to load after it. So the ones here build and read a
 * tag, and this is the only place that knows what the game wanted. 1.21.1 has its own copy of this file.
 */
public abstract class SavedBlockEntity extends BlockEntity {

    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(SavedBlockEntity.class);

    protected SavedBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** Reads back what {@link #write} wrote. */
    protected abstract void read(CompoundTag tag, HolderLookup.Provider registries);

    /** Writes everything this has to remember into a tag, which holds nothing yet. */
    protected abstract void write(CompoundTag tag, HolderLookup.Provider registries);

    /**
     * The block is going, and this with it: broken, blown up, or replaced by another. On the server, while the
     * world still has both - not when a chunk is only unloaded.
     */
    protected void goingAway(BlockPos pos, BlockState state) {
    }

    /** Puts everything this remembers into a stack, so the block placed from it is this one again. */
    public final void keepIn(ItemStack stack, HolderLookup.Provider registries) {
        // As the game writes a block entity into an item it hands over: everything it saves, with the kind of
        // block entity it is.
        try (ProblemReporter.ScopedCollector problems =
                new ProblemReporter.ScopedCollector(problemPath(), LOGGER)) {
            TagValueOutput saved = TagValueOutput.createWithContext(problems, registries);
            saveCustomOnly(saved);
            BlockItem.setBlockEntityData(stack, getType(), saved);
            stack.applyComponents(collectComponents());
        }
    }

    @Override
    protected final void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        read(SavedTags.read(input), input.lookup());
    }

    @Override
    protected final void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        CompoundTag tag = new CompoundTag();
        write(tag, level == null ? net.minecraft.core.RegistryAccess.EMPTY : level.registryAccess());
        SavedTags.write(output, tag);
    }

    @Override
    public final void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        goingAway(pos, state);
    }
}
