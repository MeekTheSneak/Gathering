package dev.gathering.neoforge;

import net.neoforged.bus.api.IEventBus;

/**
 * What only this Minecraft needs set up as the mod starts, which for this one is nothing.
 * <p>1.21.1 has its own copy: the mods this one works alongside there - Create, and Sable's moving structures - are
 * not made for anything newer, and its villagers are told their trades as the game starts.
 */
final class VersionExtras {

    private VersionExtras() {
    }

    static void install(IEventBus modBus) {
    }
}
