package dev.gathering.server;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Has the game save a player, or the piece of world a block is in, in the tick a card changed hands.
 * <p>What this mod writes down for itself - what somebody is owed, what an event is holding, who has had their
 * starter boosters - is on disk the moment it is said. The game saves a player's bag every five minutes and a chunk
 * within ten seconds. A server that is killed outright, rather than stopped, comes back with each as it was last
 * written, and the two do not agree: a booster torn open four minutes ago was in the bag again and its cards were
 * owed as well, and a prize handed over was gone from the event and never in anybody's bag.
 * <p>So whoever moves somebody's property says so here, and by the end of that tick both sides of the move are
 * written. A server that merely stops saves everything itself, and never needed this.
 * <p>Never oftener than {@link #APART} for the same player or chunk: filling a box one card at a click is a click
 * several times a second, and the last of them is saved a moment later rather than each of them.
 * <p>Server thread only.
 */
public final class WorldSaves {

    /** How many ticks apart two writes of the same thing are kept. */
    static final int APART = 40;

    /** Past this many, the ones written long enough ago to write again are let go. */
    private static final int MANY = 256;

    private record APlayer(UUID who) {
    }

    private record AChunk(ResourceKey<Level> level, int x, int z) {
    }

    /** The tick each was last written on, for as long as that decides anything. */
    private static final Map<Object, Integer> WRITTEN = new HashMap<>();

    private WorldSaves() {
    }

    /** What this player is carrying has changed. Anybody who is not on the server is passed over. */
    public static void soon(Player player) {
        if (player instanceof ServerPlayer here && here.level().getServer() != null) {
            MinecraftServer server = here.level().getServer();
            UUID who = here.getUUID();
            soon(server, new APlayer(who), () -> {
                // Whoever the server holds for them by then, and nobody if they have left: leaving saved them.
                ServerPlayer now = server.getPlayerList().getPlayer(who);
                if (now != null) {
                    SaveFiles.write(now);
                }
            });
        }
    }

    /** What is in this block has changed. */
    public static void soon(BlockEntity block) {
        if (block != null) {
            soon(block.getLevel(), block.getBlockPos());
        }
    }

    /** What was in the block here has changed, whether or not the block is still here to ask. */
    public static void soon(Level level, BlockPos where) {
        if (!(level instanceof ServerLevel here) || where == null) {
            return;
        }
        int x = where.getX() >> 4;
        int z = where.getZ() >> 4;
        soon(here.getServer(), new AChunk(here.dimension(), x, z), () -> {
            // One that has been unloaded since was saved on its way out.
            LevelChunk chunk = here.getChunkSource().getChunkNow(x, z);
            if (chunk != null) {
                SaveFiles.write(here, chunk);
            }
        });
    }

    private static void soon(MinecraftServer server, Object what, Runnable write) {
        int now = server.getTickCount();
        Integer last = WRITTEN.get(what);
        // A tick count behind the last one is another server's: a world closed and another opened.
        int from = last == null || last > now ? now : Math.max(now, last + APART);
        ServerTicks.on(what, from, () -> {
            if (WRITTEN.size() >= MANY) {
                int before = server.getTickCount() - APART;
                WRITTEN.values().removeIf(tick -> tick <= before);
            }
            WRITTEN.put(what, server.getTickCount());
            write.run();
        });
    }

    /** Forgets when anything was last written, for a server that is stopping. */
    public static void clear() {
        WRITTEN.clear();
    }
}
