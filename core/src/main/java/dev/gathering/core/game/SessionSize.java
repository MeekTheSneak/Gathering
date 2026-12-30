package dev.gathering.core.game;

import dev.gathering.core.game.event.GameEvent;
import java.util.List;
import java.util.Optional;

/**
 * How big one game may get.
 * <p>Nothing at a real table comes near either bound here. They are for the client that is not
 * playing: a token verb makes thirty-two at a time and a player may make sixty moves a second, so a
 * minute of one held down was a board past what a packet can carry - and a board that cannot be sent
 * is everybody at the table thrown off the server - while a list of cards to put in order was
 * whatever length a packet had room for, kept in the game's record for good, until the record was
 * too long to be read back and the game was gone.
 * <p>Asked where a move arrives rather than where it is folded. A game recorded before there was a
 * limit, or by a server with a higher one, still reads back whole.
 */
public final class SessionSize {

    private SessionSize() {
    }

    /**
     * Why this move is too big for this game, or empty for nearly every move there is.
     * <p>Only ever refuses making something. A table already past its limit - one a server owner has
     * since lowered - can go on playing every card on it.
     *
     * @param mostCards as many cards as one game may hold, tokens and all
     */
    public static Optional<String> denialFor(GameState state, GameEvent event, int mostCards) {
        int making = madeBy(event);
        if (making > 0 && state.cards().size() + making > mostCards) {
            return Optional.of("There are too many cards at this table to make more.");
        }
        // As many as the whole game rather than as many as the pile: an order worked out a moment ago
        // may name a card that has since been drawn, and the fold already leaves that one where it is.
        if (named(event) > state.cards().size()) {
            return Optional.of("That names more cards than there are in this game.");
        }
        return Optional.empty();
    }

    private static int madeBy(GameEvent event) {
        return switch (event) {
            case GameEvent.TokenCreated made -> made.count();
            case GameEvent.TokenCopyCreated ignored -> 1;
            case GameEvent.PaperCardCreated ignored -> 1;
            default -> 0;
        };
    }

    /** How many cards a move lists, for the moves that carry a list somebody else decided the length of. */
    private static int named(GameEvent event) {
        return switch (event) {
            case GameEvent.HandSorted sorted -> sorted.order().size();
            case GameEvent.LibraryReordered reordered -> sum(reordered.onTop(), reordered.toBottom());
            case GameEvent.Surveiled surveiled -> sum(surveiled.onTop(), surveiled.toGraveyard());
            default -> 0;
        };
    }

    private static int sum(List<?> one, List<?> other) {
        return one.size() + other.size();
    }
}
