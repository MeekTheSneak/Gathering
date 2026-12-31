package dev.gathering.village;

import dev.gathering.core.sealed.ShopCounter;
import dev.gathering.server.CardShop;
import dev.gathering.service.ServerSettings;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;

/**
 * Keeping every card shop the same shop.
 * <p>Vanilla decides a villager's trades once, when they take the job, and never looks again.
 * That is right for a librarian and wrong here twice over: it would let somebody break the
 * counter and re-place it until the shelf offered what they wanted, and it would freeze one
 * shopkeeper on the stock of the afternoon they were hired while the shop down the road moved
 * on. So the offers are brought back in step whenever somebody walks up to one.
 * <p>Bringing them back in step is not restocking. A product that is still on the counter keeps
 * however many have been sold today counted against it; only what has actually left the shelf is
 * replaced, and what replaces it is new stock and starts full. Standing in front of a shopkeeper
 * and closing the screen over and over gets you nothing.
 * <p>What it costs is today's, whatever it cost when it went on the counter. The whole offer used to
 * be kept, price and all, so a shopkeeper hired while the shop still sold for emeralds went on asking
 * for emeralds for everything that had not left the shelf since - on a server selling few sets, for
 * good - while the settings, and every shopkeeper hired after, said Mana Coins.
 */
public final class Shopkeepers {

    /** How long a turnover is, in ticks, per hour of it. */
    private static final long TICKS_AN_HOUR = 20L * 60L * 60L;

    private Shopkeepers() {
    }

    /** Whether this villager is one of ours. */
    public static boolean isShopkeeper(Villager villager) {
        return villager != null && GatheringVillagers.SHOPKEEPER.isBound()
                && villager.getVillagerData().profession().value()
                        == GatheringVillagers.SHOPKEEPER.get();
    }

    /**
     * Which turnover the world is on.
     * <p>Off the world's own clock rather than the wall's, so a server that was switched off
     * for a week comes back to the shelf it left rather than to a week of turnovers nobody
     * was there for. Every shop in the world reads the same number.
     * <p>Started from somewhere of this world's own. A new world has a game time of nearly nothing,
     * so every world on every machine began at turnover zero and every first shop anybody ever
     * walked into sold the same two things - the owner found the same play booster and the same
     * draft booster on three separate worlds. The world's seed decides where its shelf starts, so
     * two worlds open on different stock and one world's shops still all agree with each other and
     * still turn over together on the clock.
     */
    public static long rotation(Level level) {
        if (level == null) {
            return 0;
        }
        long hours = Math.max(1, ServerSettings.get().collecting().sealedRotationHours());
        return level.getGameTime() / (hours * TICKS_AN_HOUR) + startsAt(level);
    }

    /**
     * Where this world's shelf begins, which is the same every time it is asked of the same world.
     * <p>The seed, not a random: a shelf that moved when the server restarted would be a shelf
     * nobody could come back to, and one that differed between two shops in a world would be the
     * re-rollable counter the whole design refuses.
     */
    private static long startsAt(Level level) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel server)) {
            // No seed to read on a client, and nothing over there asks: the counter is the server's.
            return 0;
        }
        // Spread out rather than taken raw, because neighbouring seeds land on neighbouring shelves
        // and worlds made a second apart get seeds a second apart.
        long seed = server.getSeed();
        long mixed = seed * 0x9E3779B97F4A7C15L;
        mixed ^= mixed >>> 29;
        return Math.floorMod(mixed, 1L << 20);
    }

    /**
     * Brings one shopkeeper's counter up to date, before anybody looks at it.
     * <p>Server thread only, and cheap: ten offers at most, compared by what they sell.
     */
    public static void refresh(Villager villager) {
        if (villager == null || villager.level().isClientSide() || !isShopkeeper(villager)) {
            return;
        }
        // Never under somebody already trading. This runs as a player right-clicks, before the
        // game decides the villager is busy - so a second player walking up at a turnover moved
        // the first player's offers under their open screen, and the slot they pressed paid for
        // whatever had moved into it. The busy villager turns the second player away as always;
        // the stock turns over for whoever opens it next.
        if (villager.isTrading()) {
            return;
        }
        int level = villager.getVillagerData().level();
        long rotation = rotation(villager.level());
        // Before the offers are asked for. Cheap when the shelf is already this turnover's,
        // and when it is not it starts the reading and leaves this villager on the old stock
        // rather than waiting on a network inside a villager's brain.
        CardShop.stockFor(rotation);

        List<MerchantOffer> wanted = new ArrayList<>();
        for (int rung = 1; rung <= level; rung++) {
            for (ShopTrades.Listing listing : ShopTrades.at(rung, rotation)) {
                MerchantOffer offer = listing.offer();
                if (offer != null) {
                    wanted.add(offer);
                }
            }
        }
        if (wanted.isEmpty()) {
            // The sets have not been read yet, or this server sells nothing. Leaving what is
            // there alone is the safe direction: a shopkeeper with yesterday's stock is better
            // than one with none. Unless it is for sale for something this shop no longer takes,
            // which is what the first customer after every start was shown in a world older than
            // the Mana Coin: the old stock, for emeralds, until the shelf had been read.
            villager.getOffers().removeIf(offer -> !ShopTrades.isInWhatTheShopTakes(offer));
            return;
        }

        MerchantOffers standing = villager.getOffers();
        List<MerchantOffer> kept = new ArrayList<>(standing);
        MerchantOffers brought = new MerchantOffers();
        for (MerchantOffer offer : wanted) {
            MerchantOffer already = matching(kept, offer.getResult());
            if (already != null) {
                kept.remove(already);
                brought.add(alreadySold(offer, already.getUses()));
            } else {
                brought.add(offer);
            }
        }
        standing.clear();
        standing.addAll(brought);
    }

    /** This offer, as it stands after so many of it have been taken. */
    private static MerchantOffer alreadySold(MerchantOffer today, int uses) {
        return new MerchantOffer(today.getItemCostA(), today.getItemCostB(), today.getResult(),
                Math.min(uses, today.getMaxUses()), today.getMaxUses(), today.getXp(), today.getPriceMultiplier());
    }

    /** The standing offer selling this exact thing, or null. */
    private static MerchantOffer matching(List<MerchantOffer> standing, ItemStack result) {
        for (MerchantOffer offer : standing) {
            if (ItemStack.isSameItemSameComponents(offer.getResult(), result)) {
                return offer;
            }
        }
        return null;
    }
}
