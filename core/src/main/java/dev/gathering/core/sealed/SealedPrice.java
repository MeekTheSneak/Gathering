package dev.gathering.core.sealed;

import java.util.Locale;

/**
 * What one sealed product is worth, in boosters.
 * <p>Worked out from what is inside rather than typed in per product. A server owner sets one
 * number - what a booster costs - and everything else follows: a box of thirty costs thirty,
 * a bundle costs its packs plus what else is in it, a Commander deck costs what a hundred
 * cards would cost to open, and a pack holding four boosters' worth of rares costs four. A catalog with a price per product would be a thousand numbers
 * nobody will ever finish filling in, and a thousand places for one of them to be wrong.
 * <p><strong>No real-world price is used anywhere.</strong> Not to set this, not to weight it,
 * not to show beside it. What a card is worth on a server is discovered at its tables; a shop
 * that priced a Secret Lair off a website would be importing the supply history of a different
 * universe into somebody's Minecraft world.
 * <p>Nor is there a discount for buying big. A box is one click instead of thirty and a promo
 * that comes with it; it is not a saving, because a shop that is cheaper per pack the more you
 * buy is a shop that rewards having diamonds rather than playing.
 * <p>Pure.
 */
public final class SealedPrice {

    /**
     * How many cards a booster is taken to hold, for pricing something that has no packs in it.
     * <p>A modern booster is fourteen or fifteen; this is what a Commander deck or a Secret
     * Lair is measured against, so it is one number rather than a lookup per product.
     */
    public static final int CARDS_IN_A_BOOSTER = 15;

    /**
     * How deep a product may hold other products before this stops counting.
     * <p>A case holds boxes holds packs, which is three. Four is room to spare, and it exists
     * because the data is somebody else's: a product that holds itself would otherwise be a
     * server that never finishes starting.
     */
    public static final int MOST_NESTING = 4;

    /**
     * What a collector booster is worth: the rares of about four, and nearly all of it foil.
     * <p>It cost the same as the pack beside it, so there was never a reason to buy the other one. Counted over
     * the published sheets from Kamigawa: Neon Dynasty on, one holds between three and four rares where a play
     * booster holds one and a bit.
     */
    static final int COLLECTOR_BOOSTER = 4;

    /** What an old starter or tournament deck is worth: sixty or seventy-five cards, three of them rare. */
    static final int STARTER_BOOSTER = 3;

    /** Nothing is ever free. A product nothing can be said about still costs a booster. */
    public static final int CHEAPEST = 1;

    /** Product subtypes that are not a thing anybody can hold. */
    private static final java.util.List<String> NOT_ON_PAPER =
            java.util.List.of("mtgo", "arena", "digital", "redemption");

    private SealedPrice() {
    }

    /** What a product is worth, in the item a server prices in. */
    public static int of(SealedProduct product, SealedCatalog catalog, int perBooster) {
        return Math.max(CHEAPEST, inBoosters(product, catalog) * Math.max(1, perBooster));
    }

    /**
     * What a product is worth, in boosters.
     * <p>The unit, kept apart from the money so it can be argued about without anybody having
     * to agree on what a diamond is worth.
     */
    public static int inBoosters(SealedProduct product, SealedCatalog catalog) {
        return inBoosters(product, catalog, MOST_NESTING);
    }

    private static int inBoosters(SealedProduct product, SealedCatalog catalog, int depth) {
        if (product == null) {
            return CHEAPEST;
        }
        if (product.isOneBooster()) {
            return ofBooster(product.asBooster());
        }

        int worth = 0;

        // Boosters in the wrapper - a bundle's nine packs, a prerelease kit's six.
        for (SealedProduct.Booster booster : product.contents().boosters()) {
            worth += ofBooster(booster);
        }

        // And boxes of them, by the id of the pack they hold rather than by copying it.
        if (depth > 0 && catalog != null) {
            for (SealedProduct.Held held : product.contents().holds()) {
                SealedProduct inside = catalog.byId(held.productId());
                worth += held.count() * (inside == null
                        // A box whose pack is not in this set's catalog: it names another
                        // set's product, or the data is short. A booster each is the honest
                        // guess and it is never zero.
                        ? 1
                        : inBoosters(inside, catalog, depth - 1));
            }
        }

        // Exact cards - a bundle's foil promo, a Secret Lair's four.
        worth += asBoosters(product.contents().cards().size());

        // And decks. Their real length where the catalog has read them, and the product's
        // own card count where it has not - which is close, because that count is mostly the
        // deck. Added to what else is in the box rather than instead of it: a Commander deck
        // that comes with a sample pack is a deck and a sample pack, and pricing it as one of
        // them had a hundred cards going for two boosters.
        if (!product.contents().decks().isEmpty()) {
            worth += asBoosters(deckCards(product, catalog));
        }

        // Nothing said about what is inside at all. Its card count is the last thing to go on,
        // and a product with none of that is a booster.
        if (worth == 0) {
            worth = asBoosters(product.cardCount());
        }
        return Math.max(CHEAPEST, worth);
    }

    /**
     * What one booster is worth, against an ordinary one.
     * <p>By what it is published as rather than by weighing its sheets, which are a file per set that the shop
     * would have to fetch before it could write a price. A sample is two cards out of a collector booster and not
     * one of them, and everything else that opens as a booster is within a rare of an ordinary one.
     */
    private static int ofBooster(SealedProduct.Booster booster) {
        String kind = booster.kind();
        if (kind.startsWith("collector") && !kind.contains("sample")) {
            return COLLECTOR_BOOSTER;
        }
        return kind.equals("starter") || kind.equals("tournament") ? STARTER_BOOSTER : 1;
    }

    /**
     * How long the decks in a box are, or the box's own card count where they are unread.
     * <p>Not the lands. A bundle's thirty or forty basic lands are published as a deck, and pricing them as one
     * charged two or three boosters for what every table has a box of.
     */
    private static int deckCards(SealedProduct product, SealedCatalog catalog) {
        int cards = 0;
        for (SealedProduct.InDeck named : product.contents().decks()) {
            if (named.name().toLowerCase(Locale.ROOT).contains("land pack")) {
                continue;
            }
            SealedDeck deck = catalog == null
                    ? null : catalog.deck(named.setCode(), named.name());
            if (deck == null) {
                return product.cardCount();
            }
            cards += deck.size();
        }
        return cards;
    }

    /** How many boosters a loose pile of cards is worth, rounded up so nothing is free. */
    private static int asBoosters(int cards) {
        if (cards <= 0) {
            return 0;
        }
        return (cards + CARDS_IN_A_BOOSTER - 1) / CARDS_IN_A_BOOSTER;
    }

    /**
     * Whether a product is one this shop will ever sell.
     * <p>Two questions, and neither of them is what the data calls it. Is there anything
     * inside it at all - an art series and a subset are catalog entries rather than boxes -
     * and does it exist on paper.
     * <p>Not a list of categories. There was one, and it sold a case of fifteen prerelease
     * packs while refusing a single prerelease pack, because MTGJSON calls one
     * {@code limited_aid_case} and the other {@code limited_aid_tool} and only the first
     * happens to contain the word "case". Whether the mod can actually hand a thing over is
     * the question that matters and {@link SealedContents} answers it; a second list of words
     * to keep in step with somebody else's vocabulary only ever disagreed with it.
     */
    public static boolean isSellable(SealedProduct product) {
        if (product == null || product.contents().isEmpty()) {
            return false;
        }
        // Nothing that only exists on a screen somewhere else. An MTGO redemption is a real
        // published product and it is a code, not a box: a shop that took diamonds for one
        // would be selling something nobody in the world can open.
        String subtype = product.subtype().toLowerCase(Locale.ROOT);
        for (String elsewhere : NOT_ON_PAPER) {
            if (subtype.contains(elsewhere)) {
                return false;
            }
        }
        return true;
    }
}
