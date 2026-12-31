package dev.gathering.neoforge.test;

import com.mojang.authlib.GameProfile;
import dev.gathering.village.GatheringVillagers;
import java.io.File;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.players.GameProfileCache;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

/** What most of the in-world tests need of the game, asked for in one place, as 1.21.1 has it. */
public final class Fixtures {

    /** A cursor there is nothing on and nothing can be put on. */
    public static final SlotAccess NOWHERE = SlotAccess.NULL;

    private Fixtures() {
    }

    /** Why a test failed, for where there is no helper to say it to: a wait that is not over yet, say. */
    public static GameTestAssertException failed(String why) {
        return new GameTestAssertException(why);
    }

    /** Reads a block entity back from what one was saved as, the way loading a chunk does. */
    public static void load(BlockEntity into, CompoundTag saved, HolderLookup.Provider registries) {
        into.loadWithComponents(saved, registries);
    }

    /** Somebody behind the counter, at this level of the trade and not yet in the world, or null if none could be made. */
    public static Villager shopkeeper(GameTestHelper helper, int level) {
        Villager villager = EntityType.VILLAGER.create(helper.getLevel());
        if (villager != null) {
            villager.setVillagerData(new VillagerData(VillagerType.PLAINS, GatheringVillagers.SHOPKEEPER.get(), level));
        }
        return villager;
    }

    /** A server's memory of who is who, kept in this file, that asks here instead of asking Mojang. */
    public static GameProfileCache names(Function<String, UUID> known, File kept) {
        return new GameProfileCache((names, answer) -> {
            for (String name : names) {
                answer.onProfileLookupSucceeded(new GameProfile(known.apply(name), name));
            }
        }, kept);
    }
}
