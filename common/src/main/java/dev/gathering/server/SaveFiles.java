package dev.gathering.server;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Writes one player or one chunk the way the game writes all of them. {@link WorldSaves} decides when.
 * <p>Both are doors the game keeps to itself, opened in the access transformer and the access widener beside the
 * one {@link dev.gathering.village.LocalGameStore} goes through.
 */
final class SaveFiles {

    private SaveFiles() {
    }

    static void write(ServerPlayer player) {
        player.level().getServer().playerDataStorage.save(player);
    }

    /** Nothing at all if nothing in it has changed since it was last written. */
    static void write(ServerLevel level, LevelChunk chunk) {
        level.getChunkSource().chunkMap.save(chunk);
    }
}
