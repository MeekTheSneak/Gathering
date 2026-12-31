package dev.gathering.fabric;

import dev.gathering.core.sealed.ShopTier;
import dev.gathering.village.GatheringVillagers;
import dev.gathering.village.VillagerListings;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.trade.TradeOfferHelper;
import net.minecraft.world.entity.npc.VillagerTrades;

/** What only 1.21.1 needs set up as the mod starts: its villagers are told their trades then. */
final class VersionExtras {

    private VersionExtras() {
    }

    static void install() {
        for (int level = 1; level <= ShopTier.LEVELS; level++) {
            List<VillagerTrades.ItemListing> listings = VillagerListings.at(level);
            TradeOfferHelper.registerVillagerOffers(
                    GatheringVillagers.SHOPKEEPER.get(), level, factories -> factories.addAll(listings));
        }
    }
}
