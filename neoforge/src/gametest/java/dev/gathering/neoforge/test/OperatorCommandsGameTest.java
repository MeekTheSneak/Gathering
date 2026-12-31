package dev.gathering.neoforge.test;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.gathering.block.CollectionBlockEntity;
import dev.gathering.core.collection.CollectionRights;
import dev.gathering.item.GatheringContent;
import dev.gathering.server.Owed;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.phys.Vec3;

/**
 * The commands an operator puts something right with, and that nobody else can.
 * <p>Run through the server's own dispatcher, as the server and as a player, so what is checked is the
 * command somebody types and not the method behind it.
 */
public final class OperatorCommandsGameTest {

    /** A collection whose owner has gone can be handed to somebody who is here, by an operator and nobody else. */
    @GameTest(template = "empty")
    public static void anOperatorCanHandOverACollection(GameTestHelper helper) {
        BlockPos at = new BlockPos(3, 1, 3);
        helper.setBlock(at, GatheringContent.COLLECTION.get().defaultBlockState());
        BlockPos where = helper.absolutePos(at);
        if (!(helper.getLevel().getBlockEntity(where) instanceof CollectionBlockEntity collection)) {
            helper.fail("no collection was put down");
            return;
        }
        collection.setRights(CollectionRights.ownedBy(UUID.randomUUID()));
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        Vec3 over = Vec3.atBottomCenterOf(where).add(0, 1.2, 0);
        player.snapTo(over.x, over.y, over.z, 0f, 90f);

        String command = "gathering collection owner @s";
        CommandSourceStack asPlayer = player.createCommandSourceStack();
        if (run(helper, asPlayer.withPermission(PermissionSet.NO_PERMISSIONS), command) != 0
                || collection.rights().isOwner(player.getUUID())) {
            helper.fail("a player who runs nothing took over somebody else's collection");
            return;
        }
        if (run(helper, asPlayer.withPermission(LevelBasedPermissionSet.GAMEMASTER), command) != 1
                || !collection.rights().isOwner(player.getUUID())) {
            helper.fail("an operator could not hand over the collection they are looking at");
            return;
        }
        helper.succeed();
    }

    /** What is waiting for somebody is handed over when an operator asks, not only when they next join. */
    @GameTest(template = "empty")
    public static void whatIsOwedCanBeHandedOverNow(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.getInventory().clearContent();
        player.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 1))));
        Owed.forget(player.getUUID());
        try {
            Owed.aPack(player.getUUID(), "DMU", "draft", "");
            int handed = run(helper,
                    player.createCommandSourceStack().withPermission(LevelBasedPermissionSet.GAMEMASTER),
                    "gathering owed @s");
            if (handed != 1 || Owed.waitingFor(player.getUUID()) != 0) {
                helper.fail("the pack somebody was owed is still waiting: handed over " + handed);
                return;
            }
            helper.succeed();
        } finally {
            Owed.forget(player.getUUID());
        }
    }

    private static int run(GameTestHelper helper, CommandSourceStack as, String command) {
        try {
            return helper.getLevel().getServer().getCommands().getDispatcher().execute(command, as);
        } catch (CommandSyntaxException refused) {
            return 0;
        }
    }
}
