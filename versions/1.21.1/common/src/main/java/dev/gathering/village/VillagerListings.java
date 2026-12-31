package dev.gathering.village;

import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.VillagerTrades;

/**
 * The card shop's counter, as 1.21.1 wants it told: a list of trades per level, handed over at start.
 * <p>A newer Minecraft is told nothing, because {@link Shopkeepers#refresh} fills the counter whenever anybody
 * walks up to it. It does here too, but 1.21.1 asks for a level's trades when a villager reaches it, and one it
 * has none for would never reach the next.
 */
public final class VillagerListings {

    private VillagerListings() {
    }

    /** The listings for one level, each read off the shelf when a villager asks for it. */
    public static List<VillagerTrades.ItemListing> at(int level) {
        return java.util.stream.IntStream.range(0, dev.gathering.core.sealed.ShopCounter.PER_LEVEL)
                .<VillagerTrades.ItemListing>mapToObj(choice -> (trader, random) ->
                        ShopTrades.at(level, turnoverFor(trader)).get(choice).offer())
                .toList();
    }

    private static long turnoverFor(Entity trader) {
        return Shopkeepers.rotation(trader == null ? null : trader.level());
    }
}
