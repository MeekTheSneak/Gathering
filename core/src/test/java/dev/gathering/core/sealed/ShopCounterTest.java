package dev.gathering.core.sealed;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.jqwik.api.ForAll;
import net.jqwik.api.Label;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;
import net.jqwik.api.constraints.Size;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("The shelf every card shop stocks")
class ShopCounterTest {

    private static final SealedProduct PLAY = booster("play-pack", "Play Booster Pack", "play");
    private static final SealedProduct COLLECTOR =
            booster("coll-pack", "Collector Booster Pack", "collector");
    private static final SealedProduct SAMPLE =
            booster("coll-sample", "Collector Booster Sample Pack", "collector");
    private static final SealedProduct VALUE = booster("value", "Value Booster", "value");

    private static final SealedCatalog CATALOG =
            Catalogs.of(PLAY, COLLECTOR, SAMPLE, VALUE);

    /** Shelf order for boosters all at the same price is by name, which is the hard case. */
    private static final SealedShelf SHELF = new SealedShelf(List.of(
            new SealedShelf.Item(COLLECTOR, 2),
            new SealedShelf.Item(SAMPLE, 2),
            new SealedShelf.Item(PLAY, 2),
            new SealedShelf.Item(VALUE, 2)));

    @Test
    @DisplayName("two shopkeepers of the same level stock exactly the same things")
    void everyCounterIsTheSame() {
        // The point of the whole class. A shelf that varied per villager would be a shelf you
        // could break the counter and re-place until it offered what you wanted.
        List<SealedShelf.Item> once = ShopCounter.at(SHELF, CATALOG, 1);
        for (int again = 0; again < 20; again++) {
            assertThat(ShopCounter.at(SHELF, CATALOG, 1)).isEqualTo(once);
        }
    }

    @Test
    @DisplayName("ordinary boosters are the first shopkeeper's, and collector ones the next one's")
    void theOrdinaryPackComesFirst() {
        // By name alone the shelf leads with two collector packs, which would waste a counter.
        assertThat(ShopCounter.at(SHELF, CATALOG, 1))
                .extracting(SealedShelf.Item::name)
                .containsExactly("Play Booster Pack", "Value Booster");
        assertThat(ShopCounter.at(SHELF, CATALOG, 2))
                .extracting(SealedShelf.Item::name)
                .containsExactly("Collector Booster Pack", "Collector Booster Sample Pack");
    }

    @Test
    @DisplayName("no counter holds the same sort of thing twice while something else waits")
    void varietyBeforeOrder() {
        assertThat(ShopCounter.pick(List.of(
                new SealedShelf.Item(SAMPLE, 2),
                new SealedShelf.Item(COLLECTOR, 2),
                new SealedShelf.Item(VALUE, 2)), 2))
                .extracting(SealedShelf.Item::name)
                .containsExactly("Collector Booster Sample Pack", "Value Booster");
    }

    @Test
    @DisplayName("two sets selling the same two boosters both get their turn on the counter")
    void everySetIsSoldInItsTurn() {
        // The counter moved along by two things and then went looking for one of each kind, starting
        // from wherever it had got to - which, with two sets, was the same two packs every time. The
        // second set's boosters were never for sale however long the world ran.
        List<SealedShelf.Item> stock = new ArrayList<>();
        for (String set : List.of("one", "two")) {
            for (String kind : List.of("play", "collector")) {
                stock.add(new SealedShelf.Item(booster(set + kind, set + " " + kind, kind), 1));
            }
        }

        assertThat(ShopCounter.pick(stock, 2, 0)).extracting(SealedShelf.Item::name)
                .containsExactly("one play", "one collector");
        assertThat(ShopCounter.pick(stock, 2, 1)).extracting(SealedShelf.Item::name)
                .containsExactly("two play", "two collector");
    }

    @Property
    @Label("everything a level stocks comes round from any turnover, with no two of a kind that could be helped")
    void everythingComesRound(
            @ForAll @Size(min = 1, max = 6) List<@IntRange(min = 1, max = 8) Integer> kinds,
            @ForAll @IntRange(min = 1, max = 4) int howMany,
            @ForAll @LongRange(min = 0, max = 1_000_000) long from) {
        List<SealedShelf.Item> stock = shelfOf(kinds);
        Set<String> seen = new HashSet<>();
        for (int turnover = 0; turnover < stock.size(); turnover++) {
            List<SealedShelf.Item> counter = ShopCounter.pick(stock, howMany, from + turnover);
            assertThat(counter).hasSize(Math.min(howMany, stock.size())).doesNotHaveDuplicates();
            assertThat(counter.stream().map(item -> item.product().asBooster().kind()).distinct())
                    .hasSize(Math.min(howMany, kinds.size()));
            counter.forEach(item -> seen.add(item.name()));
        }
        assertThat(seen).hasSize(stock.size());
    }

    @Test
    @DisplayName("a level with far more of one kind gets through them one a turnover, beside something else")
    void aCrowdedLevelStillVaries() {
        // What a second-level counter is really like: every precon six sets sold, and a bundle.
        List<SealedShelf.Item> stock = shelfOf(List.of(5, 1, 1));

        List<List<SealedShelf.Item>> round = new ArrayList<>();
        for (int turnover = 0; turnover < 5; turnover++) {
            round.add(ShopCounter.pick(stock, 2, turnover));
        }

        assertThat(round).allSatisfy(counter -> assertThat(counter)
                .extracting(item -> item.product().asBooster().kind()).contains("kind0").doesNotHaveDuplicates());
        assertThat(round.stream().flatMap(List::stream).distinct()).hasSize(7);
        assertThat(ShopCounter.pick(stock, 2, 5)).as("and then round again").isEqualTo(round.get(0));
    }

    /** So many boosters of each kind, in the order a shelf has them. */
    private static List<SealedShelf.Item> shelfOf(List<Integer> kinds) {
        List<SealedShelf.Item> stock = new ArrayList<>();
        for (int kind = 0; kind < kinds.size(); kind++) {
            for (int one = 0; one < kinds.get(kind); one++) {
                stock.add(new SealedShelf.Item(
                        booster(kind + "-" + one, "Pack " + kind + "-" + one, "kind" + kind), 1));
            }
        }
        return stock;
    }

    @Test
    @DisplayName("a level with only one kind of thing still fills what it can")
    void oneKindStillFills() {
        List<SealedShelf.Item> onlyCollectors = List.of(
                new SealedShelf.Item(COLLECTOR, 2), new SealedShelf.Item(SAMPLE, 2));

        assertThat(ShopCounter.pick(onlyCollectors, 2)).hasSize(2);
        assertThat(ShopCounter.pick(List.of(new SealedShelf.Item(PLAY, 2)), 2)).hasSize(1);
    }

    @Test
    @DisplayName("nothing on the shelf is nothing on the counter")
    void anEmptyShelfIsAnEmptyCounter() {
        assertThat(ShopCounter.at(SealedShelf.EMPTY, CATALOG, 1)).isEmpty();
        assertThat(ShopCounter.pick(null, 2)).isEmpty();
        assertThat(ShopCounter.pick(List.of(new SealedShelf.Item(PLAY, 2)), 0)).isEmpty();
    }

    @Test
    @DisplayName("nothing on a shelf is priced past what one trade can carry")
    void theDearestThingIsStillBuyable() {
        // The owner's decision: a case is worth over two hundred boosters and a trade carries at
        // most two slots of sixty-four, so without a ceiling the top of the shop - what a master
        // shopkeeper sells - could not be bought at any amount of play.
        SealedProduct crate = holding("case", "Case", PLAY, 216);
        SealedCatalog catalog = Catalogs.of(PLAY, crate);
        int dearest = ShopPrice.dearest(1);

        SealedShelf shelf = SealedShelf.of(
                new MtgjsonProducts.Reading("tst", List.of(PLAY, crate), List.of()), catalog, 1, dearest);

        assertThat(shelf.items()).isNotEmpty();
        for (SealedShelf.Item item : shelf.items()) {
            assertThat(item.price())
                    .as("%s must be payable in one trade", item.name())
                    .isLessThanOrEqualTo(dearest);
            assertThat(ShopPrice.of(item.price(), 1))
                    .as("%s must have a price somebody can hand over", item.name())
                    .isPresent();
        }
        assertThat(dearest).isEqualTo(128);
    }

    @Test
    @DisplayName("a counter stocks only what this server's prices can be paid in")
    void thingsTooDearToHandOverAreNotStocked() {
        // A case worth 216 boosters, priced in a currency with no larger denomination: 216 of it
        // cannot be handed over in a trade's two slots, and the offer was simply dropped - so a
        // shopkeeper trained all the way to master, which is the reward of the whole profession,
        // had an empty counter. The display box below it can be paid for.
        SealedProduct box = holding("box", "Display Box", PLAY, 36);
        SealedProduct crate = holding("case", "Case", PLAY, 216);
        SealedCatalog catalog = Catalogs.of(PLAY, box, crate);
        SealedShelf shelf = new SealedShelf(List.of(
                new SealedShelf.Item(crate, 216), new SealedShelf.Item(box, 36)));

        assertThat(ShopTier.of(crate, catalog)).isEqualTo(ShopTier.LEVELS);
        assertThat(ShopCounter.at(shelf, catalog, ShopTier.LEVELS, 0, 1))
                .extracting(SealedShelf.Item::name)
                .containsExactly("Display Box");
        // And with a currency that can carry it, the case is what a master sells.
        assertThat(ShopCounter.at(shelf, catalog, ShopTier.LEVELS, 0, 9))
                .extracting(SealedShelf.Item::name)
                .containsExactly("Case");
    }

    /** A box holding this many of one booster, which is how a shelf's big product is built. */
    private static SealedProduct holding(String id, String name, SealedProduct pack, int howMany) {
        return new SealedProduct(id, name, "tst", "box", "", 15 * howMany,
                new SealedProduct.Contents(
                        List.of(), List.of(new SealedProduct.Held(pack.productId(), pack.name(), howMany)),
                        List.of(), List.of(), List.of(), 0));
    }

    private static SealedProduct booster(String id, String name, String kind) {
        return new SealedProduct(id, name, "tst", "booster_pack", kind, 15,
                new SealedProduct.Contents(
                        List.of(new SealedProduct.Booster("tst", kind)),
                        List.of(), List.of(), List.of(), List.of()));
    }
}
