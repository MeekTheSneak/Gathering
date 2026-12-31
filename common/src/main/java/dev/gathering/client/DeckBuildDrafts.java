package dev.gathering.client;

import dev.gathering.core.card.Sleeve;
import dev.gathering.core.collection.DeckBuild;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/**
 * A deck somebody is part way through building, kept against the collection they are building it from.
 * <p>Escape closes a screen, and on this one it threw away an hour. A deck is built over a sitting: a
 * card is picked, the box is closed to look at another, somebody comes to the door. So closing keeps what
 * was picked, what it is called and what it is sleeved in, and opening the same box again puts it back.
 * <p>Nothing leaves the box until Finish, so what is kept is a list of names and costs nobody anything. If
 * a card has gone out of the box in the meantime Finish says so, as it always did.
 * <p>The same arrangement as {@link EventDrafts}, for the same reasons: this client's own, keyed by the
 * world as well as the place, gone when the deck is built and gone when the server is left.
 */
final class DeckBuildDrafts {

    /** What was being built: the cards, what it is to be called, and what it is to be sleeved in. */
    record Draft(DeckBuild build, String name, Sleeve sleeve) {
        static final Draft BLANK = new Draft(DeckBuild.EMPTY, "", Sleeve.DEFAULT);
    }

    /** One collection: where it stands, and which world it stands in. */
    private record Box(String world, BlockPos where) {
    }

    private static final Map<Box, Draft> DRAFTS = new HashMap<>();

    /** How many collections are remembered at once. A bound rather than a number anybody will meet. */
    private static final int MOST_BOXES = 8;

    private DeckBuildDrafts() {
    }

    private static Box boxAt(BlockPos where) {
        var level = Minecraft.getInstance().level;
        return where == null || level == null
                ? null
                : new Box(level.dimension().identifier().toString(), where.immutable());
    }

    /** What was being built out of this box, or nothing yet. */
    static Draft at(BlockPos where) {
        Box which = boxAt(where);
        return which == null ? Draft.BLANK : DRAFTS.getOrDefault(which, Draft.BLANK);
    }

    /** Keeps this, or forgets what was kept where there is nothing picked to keep. */
    static void keep(BlockPos where, Draft draft) {
        Box which = boxAt(where);
        if (which == null) {
            return;
        }
        if (draft.build().total() == 0) {
            DRAFTS.remove(which);
            return;
        }
        if (DRAFTS.size() >= MOST_BOXES && !DRAFTS.containsKey(which)) {
            DRAFTS.remove(DRAFTS.keySet().iterator().next());
        }
        DRAFTS.put(which, draft);
    }

    /** Leaving a server leaves the boxes on it. */
    static void clear() {
        DRAFTS.clear();
    }
}
