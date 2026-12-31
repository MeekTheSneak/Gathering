package dev.gathering.neoforge.test;

import dev.gathering.village.GatheringVillagers;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.entity.npc.villager.VillagerType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.TagValueInput;

/** What most of the in-world tests need of the game, asked for in one place. */
public final class Fixtures {

    /** A cursor there is nothing on and nothing can be put on. */
    public static final SlotAccess NOWHERE = SlotAccess.of(() -> ItemStack.EMPTY, stack -> { });

    private Fixtures() {
    }

    /** Why a test failed, for where there is no helper to say it to: a wait that is not over yet, say. */
    public static GameTestAssertException failed(String why) {
        return new GameTestAssertException(Component.literal(why), 0);
    }

    /** Reads a block entity back from what one was saved as, the way loading a chunk does. */
    public static void load(BlockEntity into, CompoundTag saved, HolderLookup.Provider registries) {
        into.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, registries, saved));
    }

    /** Somebody behind the counter, at this level of the trade and not yet in the world, or null if none could be made. */
    public static Villager shopkeeper(GameTestHelper helper, int level) {
        Villager villager = EntityTypes.VILLAGER.create(helper.getLevel(), EntitySpawnReason.COMMAND);
        if (villager != null) {
            villager.setVillagerData(new VillagerData(
                    helper.getLevel().registryAccess().lookupOrThrow(Registries.VILLAGER_TYPE)
                            .getOrThrow(VillagerType.PLAINS),
                    BuiltInRegistries.VILLAGER_PROFESSION.wrapAsHolder(GatheringVillagers.SHOPKEEPER.get()), level));
        }
        return villager;
    }
}
