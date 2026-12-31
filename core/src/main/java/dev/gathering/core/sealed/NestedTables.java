package dev.gathering.core.sealed;

import java.util.Set;

/**
 * Loot tables of Minecraft's that are only ever rolled as part of another one.
 * <p>A trial chamber's vault pays out of {@code reward}, and {@code reward} is written as a roll of a
 * common, a rare and a unique table that sit beside it under the same folder. All four look like
 * chests. One loader changes what a finished roll gave and never sees the inner three; the other adds
 * a pool to each table as it loads, so a pack and a coin went into the vault's own table and into
 * every table inside it, and one ominous vault paid out between three and four packs.
 * <p>So a vault is one find, counted at the table it opens with.
 */
final class NestedTables {

    private static final Set<String> INSIDE_ANOTHER = Set.of(
            "minecraft:chests/trial_chambers/reward_common",
            "minecraft:chests/trial_chambers/reward_rare",
            "minecraft:chests/trial_chambers/reward_unique",
            "minecraft:chests/trial_chambers/reward_ominous_common",
            "minecraft:chests/trial_chambers/reward_ominous_rare",
            "minecraft:chests/trial_chambers/reward_ominous_unique");

    private NestedTables() {
    }

    /**
     * Whether this table is a part of another's roll and never a find of its own.
     *
     * @param id a loot table's full id, in lower case
     */
    static boolean isPartOfAnother(String id) {
        return INSIDE_ANOTHER.contains(id);
    }
}
