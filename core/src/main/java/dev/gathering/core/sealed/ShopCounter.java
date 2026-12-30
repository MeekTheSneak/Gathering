package dev.gathering.core.sealed;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What is actually on the counter, at one level.
 * <p>The same everywhere. Every card shop in the world stocks one shelf: a shopkeeper in one
 * village and a shopkeeper in the next offer the same two things at the same level, for the
 * same price. Two reasons, and the second is the important one.
 * <p>The first is that a chain of shops that all stock the same thing is what a chain of shops
 * is. The second is that anything else is a reroll. A villager's trades are decided once, when
 * they take the job, so a shelf that varied per shopkeeper would be a shelf you could break the
 * counter and re-place until it offered what you wanted - which is the librarian trick, aimed
 * at boosters, and it would make every price in the mod meaningless.
 * <p>A villager can only ever be given two trades per level, which is vanilla's number and not
 * this mod's to change. So the two are chosen for variety rather than taken off the top: two
 * collector boosters of the same set on the same counter would waste half of it - and the shelf
 * turns over, so the rest of what a set sold comes round in its own time. Every shop turns over
 * together, on the same clock, which is what keeps them all the same shop.
 * <p>Pure.
 */
public final class ShopCounter {

    /** How many things a villager is given at each level. Vanilla's number, not this mod's. */
    public static final int PER_LEVEL = 2;

    /**
     * Which boosters a counter leads with, when it has to choose.
     * <p>The ordinary pack first. Somebody walking into a card shop for the first time is
     * there for the booster everybody means by "a booster", and the collector pack is the one
     * you go back for.
     */
    private static final List<String> FIRST = List.of("play", "draft", "set", "collector");

    private ShopCounter() {
    }

    /**
     * Which sets are behind the counter this turnover.
     * <p>Every set on a shelf costs that set's own file to read - what a precon holds is
     * published beside it, and a box that cannot say what is in it cannot be sold - so a
     * server drawing from every set ever printed cannot have all of them behind one counter.
     * <p>The first set in play is always one of them: it is the set the server named, or the
     * one that is current, and somebody after this month's boosters should not have to wait
     * for the shelf to come round.
     * <p>The rest are spread across the whole of what the server draws from rather than taken
     * as a block beside it. A window that simply walked forward from the newest set would put
     * nothing but this year's product on the counter of every new world - a turnover is hours
     * of world time and a new world is on turnover zero - and would take a month of them
     * before anything old turned up. Striding means the first shop anybody walks into sells
     * one current set and five from across Magic's history, and the stride shifts by one each
     * turnover so everything still comes round.
     *
     * @param codes    the sets in play, in the order they were worked out - newest first
     * @param rotation which turnover this is, counted from when the world began
     * @param howMany  how many sets fit behind one counter
     */
    public static List<String> behindTheCounter(List<String> codes, long rotation, int howMany) {
        if (codes == null || codes.isEmpty() || howMany <= 0) {
            return List.of();
        }
        if (codes.size() <= howMany) {
            return List.copyOf(codes);
        }
        if (howMany == 1) {
            // One set behind the counter: the stride below is over howMany - 1, which is nought.
            return List.of(codes.get((int) Math.floorMod(rotation, codes.size())));
        }
        int size = codes.size();
        List<String> stocked = new ArrayList<>(howMany);
        stocked.add(codes.get(0));
        long stride = Math.max(1, size / (long) (howMany - 1));
        for (int slot = 0; slot < howMany - 1 && stocked.size() < howMany; slot++) {
            long want = Math.floorMod(rotation + slot * stride, size);
            // Forward from where the stride landed until something not already up is found,
            // which is only ever a step or two: the strides are a whole set apart.
            for (int step = 0; step < size; step++) {
                String code = codes.get((int) Math.floorMod(want + step, size));
                if (!stocked.contains(code)) {
                    stocked.add(code);
                    break;
                }
            }
        }
        return List.copyOf(stocked);
    }

    /**
     * How many times these sets have been behind the counter by now, which is how far along the
     * counter has moved.
     * <p>Not simply which turnover it is. {@link #behindTheCounter} goes by that already, so the same
     * sets are only ever up on every so-many-th turnover, and a counter counting the same way came
     * back to the same place along them: with thirty sets in play, more than a quarter of what they
     * sold could not be reached in any number of turnovers. Counted in trips round the sets instead,
     * each time they are up again is the next of their counters.
     *
     * @param rotation   which turnover this is, counted from when the world began
     * @param setsInPlay how many sets the shop draws from
     * @param howMany    how many sets fit behind one counter
     */
    public static long turnsAlong(long rotation, int setsInPlay, int howMany) {
        if (setsInPlay <= howMany) {
            // The same sets every time, so every turnover is the next time.
            return rotation;
        }
        return Math.floorDiv(rotation, setsInPlay) + Math.floorMod(rotation, setsInPlay);
    }

    /**
     * The two things a shopkeeper of this level has.
     * <p>Deterministic: the same shelf gives the same answer every time, on every counter, on
     * every server that read the same sets.
     */
    public static List<SealedShelf.Item> at(
            SealedShelf shelf, SealedCatalog catalog, int level) {
        return at(shelf, catalog, level, 0);
    }

    /**
     * The two things a shopkeeper of this level has, this many turnovers in.
     * <p>Each turnover moves along to the next things waiting, so a level with six things at it
     * shows all six over three of them - or as many as there are of the commonest kind, since two
     * of a kind are not put side by side - and then comes round again. The whole of a set is
     * buyable eventually without any single visit offering the whole of it.
     *
     * @param rotation how many turnovers along, as {@link #turnsAlong} counts them
     */
    public static List<SealedShelf.Item> at(
            SealedShelf shelf, SealedCatalog catalog, int level, long rotation) {
        return at(shelf, catalog, level, rotation, 0);
    }

    /**
     * The same, stocking only what this server's prices can actually be paid in.
     * <p>A villager is given two trades per level and the price was worked out afterwards, so a
     * choice too dear to hand over in two slots was a slot on the counter with nothing in it rather
     * than a cheaper thing sold. Worse at the top: a case is worth over two hundred boosters, the
     * default currency has no larger denomination, and so a shopkeeper trained all the way to master -
     * the whole reward of the profession - had an empty counter.
     * <p>So the dear ones are left off, and a level that ends with nothing it can sell falls back to
     * the dearest level below it that has something. A master then sells display boxes rather than
     * nothing, which is the honest answer to a currency that cannot carry a case.
     *
     * @param perBlock how many of the loose currency one of the larger denomination is worth, or 0
     *                 for a counter that is not being priced
     */
    public static List<SealedShelf.Item> at(
            SealedShelf shelf, SealedCatalog catalog, int level, long rotation, int perBlock) {
        List<SealedShelf.Item> stock = payable(ShopTier.at(shelf, catalog, level), perBlock);
        for (int below = level - 1; stock.isEmpty() && below >= 1; below--) {
            stock = payable(ShopTier.at(shelf, catalog, below), perBlock);
        }
        return pick(stock, PER_LEVEL, rotation);
    }

    /** Only the things a price can be made of, or all of them where nothing is being priced. */
    private static List<SealedShelf.Item> payable(List<SealedShelf.Item> stock, int perBlock) {
        if (perBlock <= 0) {
            return stock;
        }
        List<SealedShelf.Item> affordable = new ArrayList<>(stock.size());
        for (SealedShelf.Item item : stock) {
            if (ShopPrice.of(item.price(), perBlock).isPresent()) {
                affordable.add(item);
            }
        }
        return List.copyOf(affordable);
    }

    /**
     * As many of these as will fit, preferring variety.
     * <p>One of each kind of thing first - a play booster and a collector booster rather than
     * two collector boosters, a display box and a bundle rather than two bundles - and then
     * whatever is left in shelf order, so a level with only one kind of thing at it still
     * fills its slots.
     */
    public static List<SealedShelf.Item> pick(List<SealedShelf.Item> stock, int howMany) {
        return pick(stock, howMany, 0);
    }

    /**
     * The same, moved along by this many turnovers.
     * <p>Everything here comes round, whichever turnover it is counted from: that is what lets a shop
     * hold two things and still sell all of them.
     */
    public static List<SealedShelf.Item> pick(
            List<SealedShelf.Item> stock, int howMany, long rotation) {
        if (stock == null || stock.isEmpty() || howMany <= 0) {
            return List.of();
        }
        List<List<SealedShelf.Item>> counters = counters(byPreference(stock), howMany);
        return counters.get(Math.floorMod(rotation, counters.size()));
    }

    /** One thing on the shelf, and which kind of thing it is. */
    private record Kind(SealedShelf.Item item, String family) {
    }

    /**
     * Every counter this stock makes, in the order they go up, until everything has been on one.
     * <p>Each is the next thing still waiting for its turn, and beside it something of another kind.
     * <p>Dealt out from the beginning rather than looked for from wherever the shelf had been turned to.
     * That took the next of each kind, however far along it was - and with two sets selling a play
     * booster and a collector booster each, it was the same set's two on every turnover for ever. With
     * six sets behind the counter, three of them could never be bought from at all.
     */
    private static List<List<SealedShelf.Item>> counters(List<SealedShelf.Item> ordered, int howMany) {
        List<Kind> waiting = new ArrayList<>(ordered.size());
        for (SealedShelf.Item item : ordered) {
            waiting.add(new Kind(item, familyOf(item)));
        }
        List<Kind> hadTheirTurn = new ArrayList<>(ordered.size());
        List<List<SealedShelf.Item>> counters = new ArrayList<>();
        while (!waiting.isEmpty()) {
            List<Kind> counter = new ArrayList<>(howMany);
            for (Kind next = waiting.get(0); next != null; next = beside(counter, waiting, hadTheirTurn)) {
                counter.add(next);
                waiting.remove(next);
                hadTheirTurn.remove(next);
                if (counter.size() == howMany) {
                    break;
                }
            }
            hadTheirTurn.addAll(counter);
            counters.add(counter.stream().map(Kind::item).toList());
        }
        return counters;
    }

    /**
     * What to put beside these, or null where everything there is is on the counter already.
     * <p>Another kind of thing if there is one: out of those still waiting, the kind there is most of
     * left to get through, and otherwise whatever has been away the longest. More of the same only
     * where there is nothing else, which is better than an empty place.
     */
    private static Kind beside(List<Kind> counter, List<Kind> waiting, List<Kind> hadTheirTurn) {
        Set<String> already = new HashSet<>();
        counter.forEach(one -> already.add(one.family()));
        Map<String, Integer> left = new HashMap<>();
        waiting.forEach(one -> left.merge(one.family(), 1, Integer::sum));

        Kind best = null;
        for (Kind one : waiting) {
            if (!already.contains(one.family())
                    && (best == null || left.get(one.family()) > left.get(best.family()))) {
                best = one;
            }
        }
        if (best != null) {
            return best;
        }
        for (Kind one : hadTheirTurn) {
            if (!already.contains(one.family())) {
                return one;
            }
        }
        return !waiting.isEmpty() ? waiting.get(0) : hadTheirTurn.isEmpty() ? null : hadTheirTurn.get(0);
    }

    /**
     * What makes two things the same sort of thing.
     * <p>For a booster it is which booster - a play pack and a collector pack are two things
     * worth having both of, and the same pack out of two sets is one thing twice. For anything
     * else it is what shape the box is.
     */
    private static String familyOf(SealedShelf.Item item) {
        SealedProduct product = item.product();
        SealedProduct.Booster booster = product.asBooster();
        return booster != null ? "pack:" + booster.kind() : "box:" + product.category();
    }

    /** Shelf order, except that the ordinary booster comes before the collector one. Each thing once. */
    private static List<SealedShelf.Item> byPreference(List<SealedShelf.Item> stock) {
        List<SealedShelf.Item> ordered = new ArrayList<>(new LinkedHashSet<>(stock));
        ordered.sort(java.util.Comparator.comparingInt(ShopCounter::rankOf));
        return ordered;
    }

    private static int rankOf(SealedShelf.Item item) {
        SealedProduct.Booster booster = item.product().asBooster();
        if (booster == null) {
            return FIRST.size();
        }
        String kind = booster.kind().toLowerCase(Locale.ROOT);
        for (int rank = 0; rank < FIRST.size(); rank++) {
            if (kind.equals(FIRST.get(rank))) {
                return rank;
            }
        }
        return FIRST.size();
    }
}
