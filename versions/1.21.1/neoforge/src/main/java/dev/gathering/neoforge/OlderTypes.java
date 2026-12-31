package dev.gathering.neoforge;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** What a newer Minecraft makes with a constructor and 1.21.1 with a builder. */
final class OlderTypes {

    private OlderTypes() {
    }

    /** A block entity's type, and which blocks have one. */
    @SuppressWarnings("DataFlowIssue") // The game's own pass no fixer type either.
    static <T extends BlockEntity> BlockEntityType<T> entityType(
            BlockEntityType.BlockEntitySupplier<T> made, Block... blocks) {
        return BlockEntityType.Builder.of(made, blocks).build(null);
    }
}
