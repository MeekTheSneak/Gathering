package dev.gathering.server;

import dev.gathering.core.card.CardIdentity;
import dev.gathering.core.sealed.SealedCatalog;
import dev.gathering.core.sealed.SealedContents;
import dev.gathering.core.sealed.SealedDeck;
import dev.gathering.core.sealed.SealedProduct;
import dev.gathering.core.sealed.SealedShelf;
import dev.gathering.core.sealed.SetCatalog;
import dev.gathering.core.sealed.ShopCounter;
import dev.gathering.item.CardComponent;
import dev.gathering.item.CardItem;
import dev.gathering.item.DeckComponent;
import dev.gathering.item.DeckItem;
import dev.gathering.item.PackComponent;
import dev.gathering.item.PackItem;
import dev.gathering.item.SealedComponent;
import dev.gathering.item.SealedItem;
import dev.gathering.service.CollationService;
import dev.gathering.service.ServerSettings;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What the shopkeeper has, and what comes out of it.
 * <p>The second of the two ways into a collection. Sealed only, ever: the manufacturer sells
 * sealed and singles come from people, which is the line paper Magic proved and the one thing
 * an infinite-stock shop must not cross.
 * <p>Everything above a booster lives here rather than in the world. A chest that could hold a
 * display box would make the shop pointless, and a shop that could not sell one would make the
 * whole profession a vending machine; so a pack is something you find and a box is something
 * you buy, and the shopkeeper's level says how big a box.
 * <p>What each thing costs is {@link dev.gathering.core.sealed.SealedPrice}'s and what each
 * thing turns into is {@link SealedContents}'s. Nothing here decides either.
 * <p>Worked out once, when the server starts, and read from memory afterwards - a trade is
 * offered deep inside a villager's brain with no time to reach a network.
 */
public final class CardShop {

    private static final Logger LOGGER = LoggerFactory.getLogger("Gathering");

    /**
     * Every product this server has ever read, whatever is on the shelf today.
     * <p>A box is opened from its own product definition, and that definition used to be
     * looked up in the current stock - so a box bought in one rotation and opened in the next
     * found nothing and would not open. What is for sale is a shop's business; what a box
     * contains is the box's, and it does not change when the counter does.
     * <p>By set, so that a set read again - because the last time it came out short - is known by
     * its new reading rather than by both.
     */
    private static final Map<String, SealedCatalog> KNOWN = new java.util.concurrent.ConcurrentHashMap<>();

    /** Sets a look-up has been asked for already, so one unknown box is one read. */
    private static final java.util.Set<String> LOOKED_UP =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * The shelf and the catalog it was built from, in one object.
     * <p>Two fields would be two halves of one answer: a sale that read the new shelf and the
     * old catalog would find a product it could not look up and hand over nothing.
     *
     * @param setsInPlay how many sets this was a window of, which is what says how far along the
     *                   counter has moved
     */
    private record Stock(SealedShelf shelf, SealedCatalog catalog, int setsInPlay) {

        static final Stock NOTHING = new Stock(SealedShelf.EMPTY, SealedCatalog.EMPTY, 0);

        boolean isEmpty() {
            return shelf.isEmpty();
        }
    }

    private static volatile Stock stock = Stock.NOTHING;

    /**
     * For the in-world tests, which have no network to read a shelf from: the shop sells this.
     *
     * @return what it sold before, to put back
     */
    public static Object stockForTesting(SealedShelf shelf) {
        Stock was = stock;
        stock = new Stock(shelf, SealedCatalog.EMPTY, 0);
        return was;
    }

    /** Puts back what {@link #stockForTesting} returned. */
    public static void restockForTesting(Object was) {
        stock = was instanceof Stock kept ? kept : Stock.NOTHING;
    }

    /**
     * For the in-world tests, which have no network to read a set from: these products are known, so a
     * box of one of them opens. Added to what is known rather than replacing it, the way a read is.
     */
    public static void knowForTesting(SealedCatalog more) {
        KNOWN.put("for testing " + KNOWN.size(), more);
    }

    /** What {@link #stockedFor} says when nothing has been stocked yet. */
    private static final long NOTHING_STOCKED = -1;

    /**
     * Which turnover the shelf on it was built for, or -1 for a shelf nobody has stocked.
     * <p>Read on the server thread by every shopkeeper being looked at, written by whichever
     * restock finishes. A stale read costs one more turnover of yesterday's stock.
     */
    private static volatile long stockedFor = NOTHING_STOCKED;

    /** How long a restock that came to nothing is left before a shopkeeper being looked at tries another. */
    private static final long RETRY_NANOS = java.time.Duration.ofMinutes(5).toNanos();

    /** When the last restock that came to nothing finished, or null when the last one worked. */
    private static volatile Long cameToNothingAt;

    /** So a slow restock is not started a second time by the next villager to be looked at. */
    private static final java.util.concurrent.atomic.AtomicBoolean RESTOCKING =
            new java.util.concurrent.atomic.AtomicBoolean();

    /**
     * How many sets are behind the counter at once.
     * <p>Every set on the shelf is that set's own file - three or four megabytes - because
     * what a precon holds is published beside it and a box that cannot say what is in it
     * cannot be sold, and usually another file or two that its decks' cards were printed in. A
     * server drawing from every set ever printed would be reading a gigabyte to stock one counter,
     * so the shop stocks a window of them and the window moves on with the shelf. Over a few
     * turnovers the whole of what a server draws from has been on the counter.
     */
    private static final int MOST_SETS_STOCKED = 6;

    private CardShop() {
    }

    /**
     * Whether the shelf is being read right now.
     * <p>A shopkeeper looked at during one is on the last turnover's stock, which is the
     * intended answer rather than a fault - so anything explaining a shop can say so.
     */
    public static boolean isRestocking() {
        return RESTOCKING.get();
    }

    /** Which turnover the shelf is for, or -1 if nothing has been stocked yet. */
    public static long stockedFor() {
        return stockedFor;
    }

    /**
     * Brings the shelf up to this turnover, in the background, if it is not there already.
     * <p>Called from the server thread by every shopkeeper about to be looked at, so it must
     * be cheap to ask and must never block: the usual answer is one volatile read. When the
     * turnover really has moved on, the reading is started and the old shelf stays up until
     * the new one lands - a shopkeeper with yesterday's stock being much better than one with
     * an empty counter. It stays up as well when the new one turns out to be empty, which is what
     * every set's file failing to arrive looks like, and the turnover is tried again after a while
     * rather than being written off.
     */
    public static void stockFor(long rotation) {
        if (rotation == stockedFor || !isStocking()) {
            return;
        }
        Long failedAt = cameToNothingAt;
        if (failedAt != null && System.nanoTime() - failedAt < RETRY_NANOS) {
            return;
        }
        CollationService collation = CollationService.active().orElse(null);
        if (collation == null || !RESTOCKING.compareAndSet(false, true)) {
            return;
        }
        int perBooster = ServerSettings.get().collecting().sealedPriceBooster();
        // Which server asked. In single-player, leaving to the menu and opening another world
        // happens in one process, and this read outlives the world that started it - so its
        // result used to be published into whatever world was running when it finished.
        long asking = ServerRun.generation();
        SetsInPlay.wanted()
                .thenComposeAsync(codes -> readAll(collation,
                                ShopCounter.behindTheCounter(codes, rotation, MOST_SETS_STOCKED))
                                .thenApply(read -> build(read, perBooster, codes.size())),
                        collation.worker())
                .whenComplete((built, failure) -> {
                    try {
                        if (!ServerRun.isStill(asking)) {
                            // The world that asked has gone. Its answer is not this world's.
                            return;
                        }
                        if (failure != null || built.isEmpty()) {
                            LOGGER.warn("Could not read what this server's sets were sold as, so "
                                    + "the shop {}", stock.isEmpty() ? "has nothing to sell yet"
                                            : "keeps the stock it had", failure);
                            cameToNothingAt = System.nanoTime();
                            return;
                        }
                        stock = built;
                        stockedFor = rotation;
                        cameToNothingAt = null;
                        LOGGER.info("The shop sells {} product(s) across {} set(s)",
                                built.shelf().items().size(), built.shelf().items().stream()
                                        .map(item -> item.product().setCode()).distinct().count());
                    } finally {
                        RESTOCKING.set(false);
                    }
                });
    }


    /**
     * Whether this server's shop is open at all.
     * <p>Worth asking on its own, because a shopkeeper with nothing to sell shakes their head
     * at everybody and looks like a broken villager rather than a shut shop - so anything
     * that hires one, or explains one, needs to be able to tell those apart.
     */
    public static boolean isStocking() {
        var settings = ServerSettings.get();
        return settings.modes().collectionEnabled() && settings.collecting().sealedStoreEnabled();
    }

    /**
     * Empties the shelf, so the next shopkeeper somebody looks at stocks it again.
     * <p>Between servers, and after any settings change - and at the moment a server finishes
     * starting, which is why nothing is read here. Which sets the shop stocks depends on the
     * turnover the world is on, and there is no world to ask yet; the first shopkeeper
     * somebody walks up to says which turnover it is, and {@link #stockFor} does the reading.
     */
    public static void clear() {
        KNOWN.clear();
        LOOKED_UP.clear();
        stock = Stock.NOTHING;
        stockedFor = NOTHING_STOCKED;
        cameToNothingAt = null;
        // And the latch that says a reading is in flight. A world that stopped while one was
        // running left this set for the life of the process, so every later world had a shop
        // that would never restock - and the counter stayed empty for the rest of the session.
        RESTOCKING.set(false);
    }


    /**
     * What every shopkeeper of this level has on the counter.
     * <p>Every one of them, the same. Which is what {@link ShopCounter} is for and why it is
     * not decided per villager: trades are fixed when somebody takes the job, so a shelf that
     * varied by shopkeeper would be a shelf you could break the counter and re-place until it
     * offered what you wanted.
     * <p>Empty until the sets have been read, which is the honest answer: a villager who takes
     * the job in the first few seconds of a server offers nothing rather than offering
     * something wrong, and offers properly at their next level.
     */
    public static List<SealedShelf.Item> counterAt(int level, long rotation) {
        Stock now = stock;
        return ShopCounter.at(now.shelf(), now.catalog(), level,
                ShopCounter.turnsAlong(rotation, now.setsInPlay(), MOST_SETS_STOCKED),
                dev.gathering.service.ServerSettings.get().collecting().sealedPriceBlockWorth());
    }

    /** The item somebody is handed when they buy this. */
    public static ItemStack itemFor(SealedProduct product) {
        if (product == null) {
            return ItemStack.EMPTY;
        }
        SealedProduct.Booster booster = product.asBooster();
        if (booster != null) {
            return PackItem.of(new PackComponent(booster.setCode(), booster.kind()));
        }
        return SealedItem.of(new SealedComponent(
                product.setCode(), product.productId(), product.name()));
    }

    /**
     * What is in a box, one level down.
     * <p>A case opens into six boxes and a box into thirty-six packs, rather than a case
     * opening into two hundred and sixteen loose packs. Opening the box is the good part and
     * doing it three times is three good parts.
     * <p>Empty where the product is not one this server can look up - a box bought on a server
     * that has since been pointed at other sets, or an item an operator wrote by hand. Nothing
     * is destroyed on that path; whoever calls this hands the box back.
     */
    public static List<ItemStack> openingOf(SealedComponent box) {
        if (box == null || !box.isReal()) {
            return List.of();
        }
        // What has ever been read, not what is for sale now.
        SealedCatalog catalog = SealedCatalog.of(List.copyOf(KNOWN.values()));
        SealedProduct product = catalog.byId(box.productId());
        if (product == null) {
            return List.of();
        }
        SealedContents.Layer layer = SealedContents.opening(product, catalog);
        if (layer.isEmpty()) {
            return List.of();
        }

        List<ItemStack> out = new ArrayList<>();
        for (SealedProduct.Booster booster : layer.boosters()) {
            out.add(PackItem.of(new PackComponent(booster.setCode(), booster.kind())));
        }
        for (SealedContents.Layer.Inside inside : layer.boxes()) {
            ItemStack one = itemFor(inside.product());
            for (int copy = 0; copy < inside.count(); copy++) {
                out.add(one.copy());
            }
        }
        for (CardIdentity card : layer.cards()) {
            out.add(CardItem.of(CardComponent.of(card)));
        }
        for (SealedDeck deck : layer.decks()) {
            out.add(deckItem(deck));
        }
        return List.copyOf(out);
    }

    /**
     * A precon, sleeved and ready to sit down with.
     * <p>Its commander is in the command zone already, because that is where it was on the box
     * and because a hundred-card deck whose commander is the ninety-first card in the list is
     * a deck somebody has to fix before they can play it.
     * <p>Nobody's deck in particular: it has just been bought, so it belongs to whoever is
     * holding it, the same way it would if they had walked out of a shop with the box.
     */
    private static ItemStack deckItem(SealedDeck deck) {
        return DeckItem.of(new DeckComponent(
                deck.name(), "", Optional.empty(),
                components(deck.mainboard()),
                components(deck.commanders()),
                components(deck.sideboard()))
                // A precon is a printed product: every copy of it is the same box, the way
                // two of the same deck on a shop shelf are.
                .colored(dev.gathering.core.card.DeckColors.pick(deck.name().hashCode())));
    }

    private static List<CardComponent> components(List<CardIdentity> cards) {
        List<CardComponent> made = new ArrayList<>(cards.size());
        for (CardIdentity card : cards) {
            made.add(CardComponent.of(card));
        }
        return List.copyOf(made);
    }

    // ------------------------------------------------------------------ bits

    /**
     * Every set's catalog, read one set at a time.
     * <p>On the collation worker, one after another, because every set is a file to fetch and
     * a server asking for a dozen of them at once is a server asking somebody else's host for
     * forty megabytes at once.
     */
    private static CompletableFuture<Map<String, SetCatalog>> readAll(
            CollationService collation, List<String> codes) {
        CompletableFuture<Map<String, SetCatalog>> reading =
                CompletableFuture.completedFuture(new LinkedHashMap<>());
        for (String code : codes) {
            reading = reading.thenCompose(read -> collation.catalogFor(code)
                    .handle((found, failure) -> {
                        if (failure != null) {
                            LOGGER.warn("Could not read what {} was sold as, so the shop does "
                                    + "not stock it", code, failure);
                            return read;
                        }
                        read.put(code, found);
                        return read;
                    }));
        }
        return reading;
    }

    /**
     * Reads one set's products because somebody is holding a box from it.
     * <p>For the box bought two rotations ago: its set is not on the counter, so nothing has
     * read it this session. Asked once per set - a second unknown box of the same set waits
     * for the same read rather than starting another.
     *
     * @return whether a read was started, which is what tells the player to try again
     */
    public static boolean learn(String setCode) {
        String code = setCode == null ? "" : setCode.trim().toLowerCase(java.util.Locale.ROOT);
        CollationService collation = CollationService.active().orElse(null);
        if (code.isEmpty() || collation == null || !LOOKED_UP.add(code)) {
            return false;
        }
        long asking = ServerRun.generation();
        collation.catalogFor(code).whenComplete((found, failure) -> {
            if (failure != null || found == null) {
                // Forgotten, so a later attempt tries again rather than waiting for ever on
                // a read that failed.
                LOOKED_UP.remove(code);
                return;
            }
            if (!ServerRun.isStill(asking)) {
                // Read for a world that has since closed. Publishing it into the next one
                // would put a set on that world's shelf which nobody there asked about.
                return;
            }
            KNOWN.put(code, found.lookup());
            if (found.worthRereading()) {
                // Something in it would not come, and the box being held may be the one waiting for
                // it. The next press asks again, and the service says how often that is a new read.
                LOOKED_UP.remove(code);
            }
        });
        return true;
    }

    /**
     * One shelf out of every set that was read.
     * <p>The catalog spans all of them before any shelf is built, because a product can name
     * something published beside it: a Commander box holds a booster from the set it came out
     * with, and a starter kit names decks from another file entirely. Building each set's
     * shelf against only its own file would drop those - correctly, and needlessly.
     */
    private static Stock build(Map<String, SetCatalog> read, int perBooster, int setsInPlay) {
        if (read.isEmpty()) {
            return Stock.NOTHING;
        }
        List<SealedCatalog> lookups = new ArrayList<>();
        read.forEach((code, one) -> {
            SealedCatalog lookup = one.lookup();
            lookups.add(lookup);
            // Kept beyond this shelf: a box outlives the rotation that sold it.
            KNOWN.put(code, lookup);
        });
        SealedCatalog catalog = SealedCatalog.of(lookups);

        // Nothing is priced past what one trade can carry. Otherwise the dearest things on the
        // shelf - the cases, which is what a master shopkeeper sells - cannot be bought at any
        // amount of play, because two slots of sixty-four is the most that can change hands.
        int dearest = dev.gathering.core.sealed.ShopPrice.dearest(
                ServerSettings.get().collecting().sealedPriceBlockWorth());
        List<SealedShelf> shelves = new ArrayList<>();
        for (SetCatalog one : read.values()) {
            shelves.add(SealedShelf.of(one.products(), catalog, perBooster, dearest));
        }
        return new Stock(SealedShelf.of(shelves), catalog, setsInPlay);
    }
}
