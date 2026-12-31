package dev.gathering.server;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Writes one player or one chunk the way 1.21.1 writes all of them. {@link WorldSaves} decides when.
 * <p>Both are doors the game keeps to itself, opened in the access transformer and the access widener beside the
 * one {@link dev.gathering.village.LocalGameStore} goes through.
 */
final class SaveFiles {

    private SaveFiles() {
    }

    static void write(ServerPlayer player) {
        MinecraftServer server = player.server;
        server.playerDataStorage.save(player);
        // Whose world it is, in this Minecraft, is read back from the world's own file and not from theirs.
        if (server.isSingleplayerOwner(player.getGameProfile())) {
            server.storageSource.saveDataTag(server.registryAccess(), server.getWorldData(),
                    player.saveWithoutId(new CompoundTag()));
        }
    }

    /** Nothing at all if nothing in it has changed since it was last written. */
    static void write(ServerLevel level, LevelChunk chunk) {
        level.getChunkSource().chunkMap.save(chunk);
    }
}
