package dev.gathering.village;

import dev.gathering.core.sealed.SealedShelf;
import dev.gathering.core.sealed.ShopCounter;
import dev.gathering.core.sealed.ShopPrice;
import dev.gathering.core.sealed.ShopTier;
import dev.gathering.server.CardShop;
import dev.gathering.service.ServerSettings;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * What a shopkeeper offers, at each level.
 * <p>Worked out when somebody walks up to a shopkeeper - see {@link Shopkeepers} - rather than
 * written down as the trades of a vanilla villager are. Those are data now, read with the rest of
 * a world's, and what this server sells is not known until it has read what its sets were sold as.
 * It is asked for as a player right-clicks, so nothing here blocks or fetches: it reads a shelf
 * that was worked out at start and returns null if there is nothing at that level yet.
 * <p>Every shopkeeper has the same shelf. Not a random two of what is at their level: the same
 * two, in every village, on every counter. A villager's trades are decided once, when they take
 * the job, so anything else would be a shelf you could break the counter and re-place until it
 * offered what you wanted - the librarian trick, aimed at boosters. Which two those are is
 * {@link ShopCounter}'s and is decided from the shelf, once.
 */
public final class ShopTrades {

    /** How many times one trade can be taken before restocking, per level. */
    private static final int[] USES = {12, 8, 5, 4, 3};

    /**
     * What taking it once is worth to the shopkeeper, per level.
     * <p>As much as vanilla pays for the dearest trades, because from the second level up everything on this
     * counter is one: a trade is a collector booster, a deck or a box, and a player finds six or seven coins an hour.
     */
    private static final int[] EXPERIENCE = {2, 10, 20, 30, 30};

    /**
     * How far a price is allowed to drift, as vanilla scales it: not at all.
     * <p>Vanilla moves a trade around its base price with demand and with how a villager feels about
     * you, by so many whole items at a time. That is a rounding on a price of twenty emeralds and the
     * whole price on one of seven coins: a shopkeeper cured of being a zombie sold a seven-coin deck
     * for one. What the thing is worth is
     * {@link dev.gathering.core.sealed.SealedPrice}'s and is the same on every counter. A raid beaten
     * off still earns a while of vanilla's own discount, which is a share of the price and not this.
     */
    private static final float PRICE_DRIFT = 0f;

    private ShopTrades() {
    }

    /** One place on a counter, and what is for sale there if there is anything. */
    @FunctionalInterface
    public interface Listing {

        /** What is for sale here, or null for nothing. */
        MerchantOffer offer();
    }

    /** The listings for one level, at one turnover. */
    public static List<Listing> at(int level, long rotation) {
        List<Listing> listings = new ArrayList<>(ShopCounter.PER_LEVEL);
        for (int choice = 0; choice < ShopCounter.PER_LEVEL; choice++) {
            listings.add(new Offer(level, choice, rotation));
        }
        return List.copyOf(listings);
    }

    /** One thing on every shopkeeper's counter. */
    private record Offer(int level, int choice, long rotation) implements Listing {

        @Override
        public MerchantOffer offer() {
            List<SealedShelf.Item> counter = CardShop.counterAt(level, rotation);
            if (choice >= counter.size()) {
                // Nothing at this level, or the sets have not been read yet: a villager with
                // fewer trades rather than a broken one.
                return null;
            }
            SealedShelf.Item item = counter.get(choice);
            ItemStack result = CardShop.itemFor(item.product());
            if (result.isEmpty()) {
                return null;
            }

            var collecting = ServerSettings.get().collecting();
            int perBlock = collecting.sealedPriceBlockWorth();
            ShopPrice price = ShopPrice.of(item.price(), perBlock).orElse(null);
            if (price == null) {
                // Dearer than two stacks can carry. Not on this counter; a server that wants
                // to sell it can price a booster lower or its block higher.
                return null;
            }
            Item loose = loose();
            Item block = block();

            // The bigger pile first, so the trade reads as a price rather than as change.
            ItemCost first = price.blocks() > 0
                    ? new ItemCost(block, price.blocks())
                    : new ItemCost(loose, price.loose());
            Optional<ItemCost> second = price.blocks() > 0 && price.loose() > 0
                    ? Optional.of(new ItemCost(loose, price.loose()))
                    : Optional.empty();

            int tier = Math.clamp(level, 1, ShopTier.LEVELS) - 1;
            return new MerchantOffer(first, second, result,
                    USES[tier], EXPERIENCE[tier], PRICE_DRIFT);
        }

    }

    /**
     * What the shop takes.
     * <p>Falling back to what the mod ships with rather than to emeralds. The fallback is
     * for a server that typed an item name wrong, and quietly selling for emeralds
     * instead is the farmable economy the Mana Coin replaced, running again with
     * nothing anywhere to say so.
     */
    private static Item loose() {
        return itemNamed(ServerSettings.get().collecting().sealedPriceItem(),
                dev.gathering.item.GatheringContent.MANA_COIN.get());
    }

    /**
     * And what it takes for the dear things.
     * <p>A denomination worth one of the loose item is not a denomination: ShopPrice answers such
     * a price with two piles of the same thing, so both piles are that thing. Reading the block
     * setting anyway billed a hundred boosters as sixty-four Mana Coins and thirty-six
     * emeralds on any server that followed the config's advice and set the loose item alone.
     */
    private static Item block() {
        var collecting = ServerSettings.get().collecting();
        return collecting.sealedPriceBlockWorth() <= 1 ? loose() : itemNamed(collecting.sealedPriceBlock(),
                dev.gathering.item.GatheringContent.MANA_COIN.get());
    }

    /** Whether an offer asks for what this server's shop takes, and nothing else. */
    static boolean isInWhatTheShopTakes(MerchantOffer offer) {
        Item loose = loose();
        Item block = block();
        return java.util.stream.Stream.concat(
                        java.util.stream.Stream.of(offer.getItemCostA()), offer.getItemCostB().stream())
                .map(cost -> cost.item().value())
                .allMatch(asked -> asked == loose || asked == block);
    }

    /** The item a server named, or the one it meant if it named something that is not one. */
    private static Item itemNamed(String id, Item fallback) {
        Identifier named = Identifier.tryParse(id == null ? "" : id.trim());
        if (named == null) {
            return fallback;
        }
        // Air is an item as far as the registry is concerned, and a price of air is a shop giving
        // product away for free.
        return BuiltInRegistries.ITEM.getOptional(named).filter(found -> found != Items.AIR).orElse(fallback);
    }
}
