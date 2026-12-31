package dev.gathering.neoforge.test;

import dev.gathering.block.CollectionBlockEntity;
import dev.gathering.core.card.CardIdentity;
import dev.gathering.item.GatheringContent;
import dev.gathering.item.PackComponent;
import dev.gathering.item.PackItem;
import dev.gathering.server.Handing;
import dev.gathering.server.Owed;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.LevelResource;

/**
 * What a server that is killed outright comes back with.
 * <p>What is on disk, that is, and nothing else: so each of these reads the files the way the next start would,
 * a moment after something changed hands and long before the game would have saved anything by itself. A booster
 * opened used to be in the saved bag for another five minutes with its cards written down as owed beside it, and a
 * pack handed over was struck off what was owed and in nobody's saved bag.
 */
public final class WorldSavesGameTest {

    private static final UUID BOLT = UUID.fromString("aaaaaaaa-1111-4111-8111-111111111111");

    @GameTest(template = "empty")
    public static void whatSomebodyIsHandedIsInTheirSavedBag(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        Owed.forget(player.getUUID());
        Owed.aPack(player.getUUID(), "DMU", "draft", "");
        Owed.deliver(player);

        helper.runAfterDelay(3, () -> {
            if (Owed.waitingFor(player.getUUID()) != 0 || !savedBag(player).contains("gathering:pack")) {
                helper.fail("a pack was struck off what is owed and is not in the bag on disk: a crash now loses it");
                return;
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void aPackBeingOpenedIsOutOfTheSavedBag(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.getInventory().clearContent();
        Handing.give(player, PackItem.of(new PackComponent("blb", "play")));
        helper.runAfterDelay(3, () -> {
            if (!savedBag(player).contains("gathering:pack")) {
                helper.fail("fixture: the pack never reached the bag on disk");
                return;
            }
            // What opening one does to the hand, without the opening: that needs the internet.
            player.getInventory().clearContent();
            dev.gathering.server.WorldSaves.soon(player);
        });
        // A second write of the same bag waits its turn, and is not forgotten.
        helper.runAfterDelay(60, () -> {
            if (savedBag(player).contains("gathering:pack")) {
                helper.fail("a pack that left the hand is still in the bag on disk: a crash now makes two of it");
                return;
            }
            helper.succeed();
        });
    }

    /** The other half of a move into a box: the box, on disk, with the card in it. */
    @GameTest(template = "empty")
    public static void aCardPutAwayIsInTheSavedBox(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        helper.setBlock(at, GatheringContent.COLLECTION.get());
        BlockPos where = helper.absolutePos(at);
        ServerLevel level = helper.getLevel();
        if (!(level.getBlockEntity(where) instanceof CollectionBlockEntity box)) {
            helper.fail("fixture: no collection here");
            return;
        }
        box.put(CardIdentity.ofPrinting(BOLT, false), 3);

        helper.runAfterDelay(3, () -> level.getChunkSource().chunkMap
                .read(new ChunkPos(where.getX() >> 4, where.getZ() >> 4))
                .thenAcceptAsync(saved -> {
                    if (saved.isEmpty() || !saved.get().toString().contains("gathering:collection")) {
                        helper.fail("a card was put away and the box on disk does not have it: " + saved.isPresent());
                        return;
                    }
                    helper.succeed();
                }, level.getServer()));
    }

    private static String savedBag(ServerPlayer player) {
        Path file = player.level().getServer().getWorldPath(LevelResource.PLAYER_DATA_DIR)
                .resolve(player.getUUID() + ".dat");
        try {
            return Files.exists(file) ? NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).toString() : "";
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
