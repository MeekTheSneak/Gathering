package dev.gathering.block;

import dev.gathering.core.card.CardIdentity;
import dev.gathering.core.collection.CardTally;
import dev.gathering.core.collection.CollectionRights;
import dev.gathering.core.story.CardStory;
import dev.gathering.item.GatheringContent;
import dev.gathering.server.SavedTags;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Where a collection lives.
 * <p>One shared inventory rather than a per-player one. A private view would make this a
 * convenience; one shared pile makes it social infrastructure, which is the point - a
 * playgroup pools a collection, a gym leader keeps their decks in the clubhouse, a server
 * runs a lending library.
 * <p>Counts rather than stacks, so a real collection fits. Ten thousand cards is a few
 * hundred entries here and would be four hundred double chests anywhere else.
 * <p>Nothing about who owns it or what is in it is sent to a client with the block. A
 * collection is public to read, but reading it is a screen somebody opened on purpose, and
 * pushing every card in it to every player who walks past would be a lot of bytes for a
 * question nobody asked.
 */
public class CollectionBlockEntity extends BlockEntity {

    public static final String ID = "collection";

    private static final String CARDS_KEY = "Cards";
    private static final String COUNT_KEY = "Count";
    private static final String PRINTING_KEY = "Printing";
    private static final String CUSTOM_KEY = "Custom";
    private static final String FOIL_KEY = "Foil";
    private static final String OWNER_KEY = "Owner";
    private static final String MAY_LOOK_KEY = "MayLook";
    private static final String MAY_TAKE_KEY = "MayTake";
    private static final String MAY_ADD_KEY = "MayAdd";
    private static final String CLOSED_KEY = "Closed";
    private static final String EVERYONE_TAKES_KEY = "EveryoneTakes";
    private static final String EVERYONE_ADDS_KEY = "EveryoneAdds";
    private static final String LABEL_KEY = "Label";
    private static final String STORIED_KEY = "Storied";
    private static final String STORY_KEY = "Story";

    /**
     * What is in the box, as counts, and as the value everything else reads.
     * <p>Two of them, and this is why. A {@link CardTally} is a value - every change makes a
     * new one - which is the right shape for a thing that crosses a wire and gets compared,
     * and the wrong shape for a box somebody is taking a hundred cards out of one at a time.
     * Each {@code plus} or {@code take} copied the whole map, so at ten thousand rows a put
     * cost ten thousand entry copies and sleeving a deck cost a million of them, inside one
     * tick. Measured: a hundred puts and takes cost two milliseconds on a box of eight and
     * two hundred and fifty on a box of ten thousand.
     * <p>So the counts live in a plain map that a put touches one entry of, and the value is
     * built from it when somebody asks and kept until the next change. A screen refresh pays
     * for one; the hundred gestures before it pay for nothing.
     */
    private final java.util.LinkedHashMap<CardIdentity, Integer> counts = new java.util.LinkedHashMap<>();

    /** The value form of {@link #counts}, or null when it needs building again. */
    private CardTally cards = CardTally.EMPTY;

    /**
     * The copies in here that have a history, beside the count rather than in it.
     * <p>A collection stores counts - forty Forests is one entry with a forty on it, which is
     * what makes ten thousand cards fit - and a count cannot hold a story. So the handful of
     * cards that have one are kept as themselves alongside, and they are still counted in the
     * tally: the box holds three of a card whether or not one of them was won off somebody.
     * <p>Ordinary copies leave first. The one somebody won in an ante game stays at the bottom
     * of the box until it is the only one left, which is both what a person does with a card
     * like that and the safe way round: a trophy traded away by accident is the one loss here
     * that could not be undone.
     */
    private List<StoriedCard> storied = List.of();
    private CollectionRights rights = CollectionRights.NOBODYS;
    private String label = "";

    public CollectionBlockEntity(BlockPos pos, BlockState state) {
        super(GatheringContent.COLLECTION_ENTITY.get(), pos, state);
    }

    public CardTally cards() {
        CardTally built = cards;
        if (built == null) {
            built = new CardTally(counts);
            cards = built;
        }
        return built;
    }

    /**
     * Which version of the counts this is, for anything that keeps answers built from them.
     * <p>Moves on every change to what is counted, and on a load. Stories do not move it: a
     * search reads counts, and a history attached to one copy changes no count.
     */
    private long revision;

    /** Which version of the counts this is. See {@link #revision}. */
    public long revision() {
        return revision;
    }

    /** Says the value form is out of date, which the next reader rebuilds. */
    private void countsChanged() {
        cards = null;
        revision++;
        setChanged();
    }

    /** How many of this card are in here, without building the whole value to find out. */
    private int countOf(CardIdentity card) {
        return card == null ? 0 : counts.getOrDefault(card, 0);
    }

    public CollectionRights rights() {
        return rights;
    }

    /** What this one is called, or blank. A playgroup ends up with several. */
    public String label() {
        return label;
    }

    public void setLabel(String newLabel) {
        this.label = newLabel == null ? "" : newLabel;
        setChanged();
    }

    /** Claimed by whoever put it down, once. A collection already owned is left alone. */
    public void claimFor(UUID player) {
        if (player == null || rights.owner() != null) {
            return;
        }
        rights = CollectionRights.ownedBy(player);
        setChanged();
    }

    public void setRights(CollectionRights newRights) {
        this.rights = newRights == null ? CollectionRights.NOBODYS : newRights;
        setChanged();
    }

    /** One card in here that remembers something, and what it remembers. */
    public record StoriedCard(CardIdentity card, CardStory story) {
    }

    /** The ones with a history, oldest first. */
    public List<StoriedCard> storied() {
        return storied;
    }

    /**
     * Puts one card in, keeping whatever it remembers.
     * <p>The count goes up either way; the story is kept beside it. A collection that quietly
     * dropped a card's history the moment it was put away would be the one place in the mod
     * that destroys something a player cannot get back.
     */
    public void putStoried(CardIdentity card, CardStory story) {
        put(card, 1);
        keepStory(card, story);
    }

    /** Keeps one history for a copy already counted in here. See {@link #keepStories}. */
    public void keepStory(CardIdentity card, CardStory story) {
        keepStories(List.of(new StoriedCard(card, story)));
    }

    /**
     * Keeps histories for copies already counted in here, in one pass: a deck poured back in, whose cards
     * go in by count and whose histories come with them, one per copy.
     * <p>Never more stories of a card than copies of it. One past that would be a history attached to
     * nothing, handed to whoever took the next copy of that printing out - which is what {@link #prune}
     * exists to stop. Past the box's bound the story is what is lost, as it is for a card put in by hand.
     */
    public void keepStories(List<StoriedCard> more) {
        if (more == null || more.isEmpty()) {
            return;
        }
        Map<CardIdentity, Integer> kept = new java.util.HashMap<>();
        for (StoriedCard one : storied) {
            kept.merge(one.card(), 1, Integer::sum);
        }
        List<StoriedCard> after = new java.util.ArrayList<>(storied);
        for (StoriedCard one : more) {
            if (one == null || one.card() == null || one.story() == null || one.story().isEmpty()
                    || after.size() >= MOST_STORIED || kept.getOrDefault(one.card(), 0) >= countOf(one.card())) {
                continue;
            }
            after.add(one);
            kept.merge(one.card(), 1, Integer::sum);
        }
        if (after.size() == storied.size()) {
            return;
        }
        storied = List.copyOf(after);
        setChanged();
    }

    /**
     * How many stories one box keeps.
     * <p>A bound rather than a rule anybody will meet: these are cards won, traded for and
     * pulled as rares, so a box with a thousand of them is a box somebody has played a great
     * deal with. Past it the count still rises and the story is what is lost, because a card
     * that stopped being storable would be a card somebody could not put away.
     */
    private static final int MOST_STORIED = 1024;

    /**
     * Takes the story of one copy of this card, if a copy in here has one.
     * <p>Asked for only once the plain copies are gone, so what comes out of a box is an
     * ordinary card until there are no ordinary ones left. The most recently put away comes
     * out first: it is the one somebody is most likely to be looking for.
     */
    public CardStory takeStory(CardIdentity card) {
        for (int index = storied.size() - 1; index >= 0; index--) {
            if (!storied.get(index).card().equals(card)) {
                continue;
            }
            List<StoriedCard> fewer = new java.util.ArrayList<>(storied);
            CardStory story = fewer.remove(index).story();
            storied = List.copyOf(fewer);
            setChanged();
            return story;
        }
        return CardStory.NONE;
    }

    /** How many copies of this card in here have a history. */
    public int storiedCount(CardIdentity card) {
        int found = 0;
        for (StoriedCard one : storied) {
            if (one.card().equals(card)) {
                found++;
            }
        }
        return found;
    }

    /**
     * Puts cards in.
     * <p>Says nothing about whether they were allowed to; that is asked before this is
     * called, by whoever has the player.
     */
    public void put(CardIdentity card, int howMany) {
        if (card == null || howMany <= 0) {
            return;
        }
        counts.merge(card, howMany, Integer::sum);
        countsChanged();
    }

    public void putAll(CardTally more) {
        if (more == null || more.isEmpty()) {
            return;
        }
        for (Map.Entry<CardIdentity, Integer> entry : more.counts().entrySet()) {
            counts.merge(entry.getKey(), entry.getValue(), Integer::sum);
        }
        countsChanged();
    }

    /** Copies taken out, and the histories that came out with them. */
    public record Taken(int took, List<CardStory> stories) {

        public Taken {
            stories = stories == null ? List.of() : List.copyOf(stories);
        }
    }

    /**
     * Takes copies out and hands back the histories that leave with them.
     * <p>Not something a caller can do with {@link #take} and {@link #takeStory} in either
     * order. Taking first prunes the stories the box no longer has copies for - that is what
     * makes a history belong to a copy rather than to a printing - so by then they are gone;
     * and taking the stories first means guessing how many copies will actually come out.
     * Both were got wrong here in turn, and the visible result was the same either way: the
     * card somebody won off somebody else came out of the box as an ordinary card, its
     * history deleted behind it with nothing anywhere to say it had ever had one.
     * <p>Ordinary copies leave first, so the histories that leave are the last ones: a box
     * holding four copies of which one is a trophy hands out three plain cards before the
     * trophy is touched at all.
     */
    public Taken takeWithStories(CardIdentity card, int howMany) {
        int copies = countOf(card);
        int stories = storiedCount(card);
        int leaving = Math.max(0, Math.min(howMany, copies) - (copies - stories));
        List<CardStory> came = new java.util.ArrayList<>(leaving);
        for (int one = 0; one < leaving; one++) {
            came.add(takeStory(card));
        }
        return new Taken(take(card, howMany), came);
    }

    /** Takes cards out, and says how many actually came. */
    public int take(CardIdentity card, int howMany) {
        if (card == null || howMany <= 0) {
            return 0;
        }
        int has = counts.getOrDefault(card, 0);
        int took = Math.min(has, howMany);
        if (took <= 0) {
            return 0;
        }
        if (took == has) {
            counts.remove(card);
        } else {
            counts.put(card, has - took);
        }
        countsChanged();
        prune(card);
        return took;
    }

    /**
     * Drops stories the box no longer has copies to hang them on.
     * <p>Here rather than at each place cards leave, because they leave several ways - one at
     * a time into a hand, a hundred at a time into a deck being sleeved - and a story left
     * behind by a copy that has gone would be a card's history attached to nothing, handed to
     * whoever took the next copy of that printing out. One rule, at the one door every
     * departure goes through.
     * <p>The oldest go first, so what is left is the most recent history the box holds.
     */
    private void prune(CardIdentity card) {
        int copies = countOf(card);
        int stories = storiedCount(card);
        if (stories <= copies) {
            return;
        }
        List<StoriedCard> kept = new java.util.ArrayList<>(storied);
        int dropping = stories - copies;
        for (int index = 0; index < kept.size() && dropping > 0; ) {
            if (kept.get(index).card().equals(card)) {
                kept.remove(index);
                dropping--;
            } else {
                index++;
            }
        }
        storied = List.copyOf(kept);
    }

    // ------------------------------------------------------------ on the disk

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        CompoundTag tag = SavedTags.read(input);
        counts.clear();
        counts.putAll(readCards(tag).counts());
        cards = null;
        revision++;
        storied = readStoried(tag);
        label = tag.getStringOr(LABEL_KEY, "");
        UUID owner = SavedTags.hasUuid(tag, OWNER_KEY) ? SavedTags.uuid(tag, OWNER_KEY) : null;
        // Written as "closed" rather than "open" so a collection saved before there was a lock - and one
        // whose tag has lost the key - loads open, which is what it was.
        // Written as "closed" rather than "open" so a collection saved before there was a lock - and one
        // whose tag has lost the key - loads open, which is what it was.
        CollectionRights.Everyone everyone = new CollectionRights.Everyone(
                !tag.getBooleanOr(CLOSED_KEY, false), tag.getBooleanOr(EVERYONE_TAKES_KEY, false), tag.getBooleanOr(EVERYONE_ADDS_KEY, false));
        rights = new CollectionRights(owner, everyone, readPlayers(tag, MAY_LOOK_KEY),
                readPlayers(tag, MAY_TAKE_KEY), readPlayers(tag, MAY_ADD_KEY));
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        CompoundTag tag = new CompoundTag();
        writeCards(tag);
        writeStoried(tag);
        if (!label.isEmpty()) {
            tag.putString(LABEL_KEY, label);
        }
        if (rights.owner() != null) {
            SavedTags.putUuid(tag, OWNER_KEY, rights.owner());
        }
        if (!rights.everyone().looks()) {
            tag.putBoolean(CLOSED_KEY, true);
        }
        if (rights.everyone().takes()) {
            tag.putBoolean(EVERYONE_TAKES_KEY, true);
        }
        if (rights.everyone().adds()) {
            tag.putBoolean(EVERYONE_ADDS_KEY, true);
        }
        writePlayers(tag, MAY_LOOK_KEY, rights.mayLook());
        writePlayers(tag, MAY_TAKE_KEY, rights.mayTake());
        writePlayers(tag, MAY_ADD_KEY, rights.mayAdd());
        SavedTags.write(output, tag);
    }

    /**
     * The cards in here that remember something, off the disk.
     * <p>Through the same codec the component on an item uses, so a card put away and taken
     * out again is the same card - one written format for one thing, rather than two that can
     * come to disagree about what a story is.
     */
    private static List<StoriedCard> readStoried(CompoundTag tag) {
        if (!(tag.get(STORIED_KEY) instanceof ListTag)) {
            return List.of();
        }
        ListTag stored = tag.getListOrEmpty(STORIED_KEY);
        List<StoriedCard> found = new java.util.ArrayList<>(stored.size());
        for (int index = 0; index < stored.size(); index++) {
            CompoundTag entry = stored.getCompoundOrEmpty(index);
            boolean foil = entry.getBooleanOr(FOIL_KEY, false);
            CardIdentity card = SavedTags.hasUuid(entry, PRINTING_KEY)
                    ? CardIdentity.ofPrinting(SavedTags.uuid(entry, PRINTING_KEY), foil)
                    : entry.contains(CUSTOM_KEY)
                            ? CardIdentity.ofCustom(entry.getStringOr(CUSTOM_KEY, ""), foil)
                            : null;
            if (card == null) {
                continue;
            }
            dev.gathering.item.StoryComponent.CODEC
                    .parse(net.minecraft.nbt.NbtOps.INSTANCE, entry.get(STORY_KEY))
                    .result()
                    // A story that will not parse is a card that has forgotten, never a
                    // collection that will not load: somebody's box is not worth losing over
                    // a chapter an older version wrote differently.
                    .ifPresent(story -> found.add(new StoriedCard(card, story.story())));
        }
        return List.copyOf(found);
    }

    private void writeStoried(CompoundTag tag) {
        if (storied.isEmpty()) {
            return;
        }
        ListTag stored = new ListTag();
        for (StoriedCard one : storied) {
            CompoundTag written = new CompoundTag();
            one.card().printing().ifPresentOrElse(
                    printing -> SavedTags.putUuid(written, PRINTING_KEY, printing),
                    () -> one.card().custom().ifPresent(
                            custom -> written.putString(CUSTOM_KEY, custom)));
            if (one.card().foil()) {
                written.putBoolean(FOIL_KEY, true);
            }
            dev.gathering.item.StoryComponent.CODEC
                    .encodeStart(net.minecraft.nbt.NbtOps.INSTANCE,
                            dev.gathering.item.StoryComponent.of(one.story()))
                    .result()
                    .ifPresent(story -> written.put(STORY_KEY, story));
            stored.add(written);
        }
        tag.put(STORIED_KEY, stored);
    }

    /**
     * Reads the tally back.
     * <p>An entry that will not read is dropped and the rest are kept. Losing one card of ten
     * thousand to a corrupted byte is a bad day; losing all ten thousand because of it is the
     * end of somebody's server.
     */
    private static CardTally readCards(CompoundTag tag) {
        ListTag stored = tag.getListOrEmpty(CARDS_KEY);
        CardTally.Builder building = CardTally.builder();
        for (int index = 0; index < stored.size(); index++) {
            CompoundTag entry = stored.getCompoundOrEmpty(index);
            int count = entry.getIntOr(COUNT_KEY, 0);
            if (count <= 0) {
                continue;
            }
            boolean foil = entry.getBooleanOr(FOIL_KEY, false);
            if (SavedTags.hasUuid(entry, PRINTING_KEY)) {
                building.add(CardIdentity.ofPrinting(SavedTags.uuid(entry, PRINTING_KEY), foil), count);
            } else if (!entry.getStringOr(CUSTOM_KEY, "").isBlank()) {
                building.add(CardIdentity.ofCustom(entry.getStringOr(CUSTOM_KEY, ""), foil), count);
            }
        }
        return building.build();
    }

    private void writeCards(CompoundTag tag) {
        ListTag stored = new ListTag();
        for (Map.Entry<CardIdentity, Integer> entry : counts.entrySet()) {
            CardIdentity card = entry.getKey();
            CompoundTag written = new CompoundTag();
            card.printing().ifPresent(printing -> SavedTags.putUuid(written, PRINTING_KEY, printing));
            card.custom().ifPresent(custom -> written.putString(CUSTOM_KEY, custom));
            if (card.foil()) {
                written.putBoolean(FOIL_KEY, true);
            }
            written.putInt(COUNT_KEY, entry.getValue());
            stored.add(written);
        }
        tag.put(CARDS_KEY, stored);
    }

    private static Set<UUID> readPlayers(CompoundTag tag, String key) {
        ListTag stored = tag.getListOrEmpty(key);
        Set<UUID> players = new LinkedHashSet<>();
        for (int index = 0; index < stored.size(); index++) {
            players.add(SavedTags.uuid(stored.get(index)));
        }
        return players;
    }

    private static void writePlayers(CompoundTag tag, String key, Set<UUID> players) {
        if (players.isEmpty()) {
            return;
        }
        ListTag stored = new ListTag();
        for (UUID player : players) {
            stored.add(SavedTags.uuidTag(player));
        }
        tag.put(key, stored);
    }

}
