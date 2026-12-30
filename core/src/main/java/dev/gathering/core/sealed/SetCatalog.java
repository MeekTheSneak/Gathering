package dev.gathering.core.sealed;

import com.google.gson.JsonObject;
import dev.gathering.core.booster.BoosterCodecException;
import dev.gathering.core.booster.MtgjsonCollation;
import dev.gathering.core.booster.MtgjsonFeed;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * One set's file, read for everything a shop needs out of it.
 * <p>Products and decks together because they are two halves of one answer and one file: a precon
 * is published in {@code sealedProduct} and the hundred cards it names are published in
 * {@code decks}, and reading the file twice to get them would be a second parse of thirty
 * megabytes for a join.
 * <p>And what the two of them borrow. A Commander deck is new cards from its own set and the rest of
 * a hundred from the set it came out beside, a theme deck is cards from the whole of its block, and
 * a bundle's promo is a promo set's: read with nothing but its own file, more than half the decks
 * on the shelf were short, and most of those by a quarter or more. So the sets the file says its
 * cards are in are fetched as well, one at a time and only until nothing is missing.
 * <p>Blocks on the network and on the disk, as {@link MtgjsonFeed} does.
 *
 * @param worthRereading whether something is missing from it that may come another time
 */
public record SetCatalog(MtgjsonProducts.Reading products, MtgjsonDecks.Reading decks, boolean worthRereading) {

    /**
     * As many files as one set's products are read out of, its own among them.
     * <p>Nine others is the most a real set asks for, and most ask for one.
     */
    private static final int MOST_SETS = 16;

    /**
     * Everything one set sold.
     *
     * @throws IOException when the set's own file could not be fetched, which is worth trying again
     *                     later. One it borrows from is a note and {@link #worthRereading} instead.
     */
    public static SetCatalog read(MtgjsonFeed feed, String setCode) throws IOException, BoosterCodecException {
        JsonObject file = feed.setFile(setCode).orElse(null);
        if (file == null) {
            return new SetCatalog(new MtgjsonProducts.Reading(setCode, List.of(),
                    List.of(setCode + " is not a set with a file")), MtgjsonDecks.Reading.NOTHING, false);
        }
        Map<String, UUID> printings = MtgjsonCollation.printings(file);
        MtgjsonFeed.Companions companions = feed.companionsOf(setCode, MOST_SETS);
        while (true) {
            MtgjsonProducts.Reading products = MtgjsonProducts.read(file, printings);
            MtgjsonDecks.Reading decks = MtgjsonDecks.read(file, printings);
            Optional<String> next = nextToFetch(products, decks, companions);
            if (next.isEmpty()) {
                List<String> notes = new ArrayList<>(products.notes());
                notes.addAll(companions.troubles());
                return new SetCatalog(
                        new MtgjsonProducts.Reading(
                                products.setCode(), products.products(), products.alsoNeeds(), notes),
                        decks, companions.worthAskingAgain());
            }
            companions.ask(next.get()).ifPresent(lent -> printings.putAll(lent.printings()));
        }
    }

    /**
     * The one set to fetch next, or empty when nothing sold is short of anything more can be done about.
     * <p>A loose card says which set it is in and a deck only which sets its cards are in between them,
     * so the loose cards' are asked for first and then whichever set the most short decks name. Asked
     * again after each one: a deck says every set it draws on, and often the first of them finishes it.
     * <p>Only for what this set sells. March of the Machine publishes decks that were lent out in Arena
     * beside the ones it sold, and between them those reach into fifty-nine sets.
     */
    private static Optional<String> nextToFetch(
            MtgjsonProducts.Reading products, MtgjsonDecks.Reading decks, MtgjsonFeed.Companions companions) {
        for (String source : products.alsoNeeds()) {
            if (!companions.hasAsked(source)) {
                return Optional.of(source);
            }
        }
        Set<SealedProduct.InDeck> sold = new HashSet<>();
        for (SealedProduct product : products.products()) {
            if (SealedPrice.isSellable(product) && product.contents().undecided() == 0) {
                product.contents().decks().forEach(deck -> sold.add(folded(deck)));
            }
        }
        Map<String, Integer> wanted = new LinkedHashMap<>();
        for (MtgjsonDecks.ShortDeck one : decks.shortOf()) {
            if (sold.contains(folded(one.deck()))) {
                for (String source : one.sources()) {
                    if (!companions.hasAsked(source)) {
                        wanted.merge(source, 1, Integer::sum);
                    }
                }
            }
        }
        String most = null;
        for (Map.Entry<String, Integer> each : wanted.entrySet()) {
            if (most == null || each.getValue() > wanted.get(most)) {
                most = each.getKey();
            }
        }
        return Optional.ofNullable(most);
    }

    /** A deck's name as {@link SealedDeck#is} compares it, which is whatever case each side wrote it in. */
    private static SealedProduct.InDeck folded(SealedProduct.InDeck deck) {
        return new SealedProduct.InDeck(deck.name().toLowerCase(Locale.ROOT), deck.setCode());
    }

    /**
     * Both lookups, as the pure rules want them.
     * <p>While something missing may still come, a deck or a product short of a card is one this says it
     * does not know. A box somebody already has then stays shut and is asked about again, rather than
     * being torn open on a bad minute for sixty of its hundred cards.
     */
    public SealedCatalog lookup() {
        if (!worthRereading) {
            return SealedCatalog.of(products, decks);
        }
        return SealedCatalog.of(
                new MtgjsonProducts.Reading(products.setCode(),
                        products.products().stream().filter(each -> each.contents().unbridged() == 0).toList(),
                        products.notes()),
                new MtgjsonDecks.Reading(
                        decks.decks().stream().filter(SealedDeck::isWhole).toList(), List.of(), decks.notes()));
    }
}
