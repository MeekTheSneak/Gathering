package dev.gathering.core.game;

import static dev.gathering.core.game.GameFixtures.ALICE;
import static dev.gathering.core.game.GameFixtures.BOB;
import static org.assertj.core.api.Assertions.assertThat;

import dev.gathering.core.game.event.GameEvent;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Which cards in a library a player may name")
class LibraryReachTest {

    private final GameSession session = GameFixtures.twoPlayerTable(20);

    private List<CardInstanceId> library() {
        return session.state().contents(ALICE, Zone.LIBRARY);
    }

    private boolean refused(GameEvent event) {
        return LibraryReach.denialFor(session.state(), event, Set.of()).isPresent();
    }

    private static GameEvent toHand(CardInstanceId card) {
        return new GameEvent.CardMoved(ALICE, card, ZoneRef.of(ALICE, Zone.HAND), Placement.TOP);
    }

    @Test
    @DisplayName("nothing of a library nobody has opened, whatever the move is")
    void aClosedLibraryIsClosed() {
        CardInstanceId seventh = library().get(6);
        for (GameEvent naming : List.of(
                toHand(seventh),
                toHand(library().get(0)),
                new GameEvent.CardMoved(ALICE, seventh, ZoneRef.of(ALICE, Zone.LIBRARY), Placement.TOP),
                new GameEvent.LibraryReordered(ALICE, ALICE, List.of(seventh), List.of()),
                new GameEvent.Surveiled(ALICE, ALICE, List.of(), List.of(seventh)),
                new GameEvent.CardNoted(ALICE, seventh, "this one"),
                new GameEvent.CardFacingSet(ALICE, seventh, Facing.FACE_UP),
                new GameEvent.CardPinged(ALICE, seventh),
                new GameEvent.TokenCopyCreated(ALICE, seventh, ALICE))) {
            assertThat(refused(naming)).as(naming.toString()).isTrue();
        }
    }

    @Test
    @DisplayName("all of it while it is being searched, and none of it after")
    void aSearchOpensAllOfIt() {
        CardInstanceId seventh = library().get(6);
        session.submit(new GameEvent.LibrarySearched(ALICE, ALICE));
        assertThat(refused(toHand(seventh))).isFalse();

        session.submit(new GameEvent.LibraryClosed(ALICE));
        assertThat(refused(toHand(seventh))).isTrue();
    }

    @Test
    @DisplayName("as many off the top as a look or a reveal shows")
    void aLookOpensTheTop() {
        session.submit(new GameEvent.LibraryLooked(ALICE, ALICE, 3));
        assertThat(refused(toHand(library().get(2)))).isFalse();
        assertThat(refused(toHand(library().get(3)))).isTrue();
        assertThat(refused(new GameEvent.LibraryReordered(ALICE, ALICE,
                List.of(library().get(2), library().get(0)), List.of(library().get(1))))).isFalse();

        // A reveal is to the room: anybody at the table may move what everybody can read.
        session.submit(new GameEvent.LibraryRevealed(BOB, BOB, 1));
        CardInstanceId shown = session.state().contents(BOB, Zone.LIBRARY).get(0);
        assertThat(LibraryReach.openTo(session.state(), ALICE)).contains(shown);
    }

    @Test
    @DisplayName("everything picked in one look, though the first of them closes it")
    void aHandfulPickedTogetherGoesTogether() {
        session.submit(new GameEvent.LibraryLooked(ALICE, ALICE, 4));
        List<CardInstanceId> four = List.copyOf(library().subList(0, 4));
        Set<CardInstanceId> picked = LibraryReach.openTo(session.state(), ALICE);
        for (CardInstanceId card : four) {
            assertThat(LibraryReach.denialFor(session.state(), toHand(card), picked)).isEmpty();
            session.submit(toHand(card));
        }
        assertThat(LibraryReach.denialFor(session.state(), toHand(library().get(0)), picked)).isPresent();
    }

    @Test
    @DisplayName("cards anywhere else are not its business")
    void onlyLibraries() {
        session.submit(new GameEvent.CardsDrawn(ALICE, ALICE, 2));
        CardInstanceId held = GameFixtures.firstInHand(session, ALICE);
        assertThat(refused(new GameEvent.CardMoved(
                ALICE, held, ZoneRef.of(ALICE, Zone.LIBRARY), Placement.BOTTOM))).isFalse();

        // Worked out a moment before one of them went back into the library.
        List<CardInstanceId> hand = List.copyOf(session.state().contents(ALICE, Zone.HAND));
        session.submit(new GameEvent.CardMoved(ALICE, held, ZoneRef.of(ALICE, Zone.LIBRARY), Placement.BOTTOM));
        assertThat(refused(new GameEvent.HandSorted(ALICE, ALICE, hand))).isFalse();
        assertThat(refused(new GameEvent.CommanderTaxChanged(ALICE, ALICE, held, 2))).isFalse();
        assertThat(refused(new GameEvent.CommanderDamageChanged(ALICE, BOB, held, 3))).isFalse();
    }

    @Test
    @DisplayName("and one that leaves a library says so in the log")
    void theLogSaysWhereItCameFrom() {
        session.submit(new GameEvent.LibrarySearched(ALICE, ALICE));
        GameEvent fetch = toHand(library().get(6));
        assertThat(fetch.describe(session.state()).key()).startsWith("log.gathering.card_moved_from_library");
        GameEvent tuck = new GameEvent.CardMoved(
                ALICE, library().get(6), ZoneRef.of(ALICE, Zone.LIBRARY), Placement.BOTTOM);
        assertThat(tuck.describe(session.state()).key()).startsWith("log.gathering.card_moved_bottom");
    }
}
