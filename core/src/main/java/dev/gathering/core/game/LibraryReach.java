package dev.gathering.core.game;

import dev.gathering.core.game.event.GameEvent;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Which cards in a library a player may put a finger on: the ones they can see, and no others.
 * <p>The cards of a library have a number each from the moment the deck is put down, in the order of the decklist,
 * and whoever owns the deck knows that order. So a client that had been edited could name the seventh card of its
 * own list while it lay face down in the middle of the library, and have it moved into hand or on top - with
 * nothing in the log but "moved a card". Every way this mod itself asks for a card out of a library comes after
 * something has opened it: a search opens all of it, a look the top few, a reveal the top few to the room. This asks
 * that of a move that names one, whichever move it is.
 * <p>Asked where a move arrives, not where it is folded. The server moves cards nobody can see all day long - a deck
 * dealt, a cascade, cards put under in an order nobody chose - and a game recorded before this still reads back.
 */
public final class LibraryReach {

    /** What the player is told. Also what an honest one is told whose look at the library had already closed. */
    public static final String NOT_SHOWN = "You are not looking at that card.";

    private LibraryReach() {
    }

    /**
     * Every card in a library that this seat can see right now.
     * <p>Taken once for several moves sent together: the first card out of a look at the top few closes the look,
     * and the rest of that same handful were picked while it was open.
     */
    public static Set<CardInstanceId> openTo(GameState state, SeatId viewer) {
        Set<CardInstanceId> open = new HashSet<>();
        for (SeatId library : state.seats()) {
            List<CardInstanceId> cards = state.contents(library, Zone.LIBRARY);
            open.addAll(cards.subList(0, Math.min(cards.size(), state.openCardsOf(viewer, library))));
        }
        return open;
    }

    /**
     * Why this move may not name what it names, or empty for nearly every move there is.
     *
     * @param picked what was open when the player chose, from {@link #openTo}. What is open by now counts as well.
     */
    public static Optional<String> denialFor(GameState state, GameEvent event, Set<CardInstanceId> picked) {
        if (namesNoCardToTouch(event)) {
            return Optional.empty();
        }
        Set<CardInstanceId> open = null;
        for (CardInstanceId card : EventTargets.cardsNamedBy(event)) {
            if (picked.contains(card)
                    || state.locationOf(card).map(ZoneRef::zone).orElse(null) != Zone.LIBRARY) {
                continue;
            }
            if (open == null) {
                open = openTo(state, event.actor());
            }
            if (!open.contains(card)) {
                return Optional.of(NOT_SHOWN);
            }
        }
        return Optional.empty();
    }

    /**
     * A commander's tax and damage are counted against its name, wherever it has got to: one tucked into its library
     * has still dealt what it dealt. And an order for a hand leaves alone whatever has left the hand since it was
     * worked out, which may be a card that has just gone into the library.
     */
    private static boolean namesNoCardToTouch(GameEvent event) {
        return event instanceof GameEvent.CommanderDamageChanged
                || event instanceof GameEvent.CommanderTaxChanged
                || event instanceof GameEvent.HandSorted;
    }
}
