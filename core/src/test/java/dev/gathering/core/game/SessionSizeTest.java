package dev.gathering.core.game;

import static dev.gathering.core.game.GameFixtures.ALICE;
import static org.assertj.core.api.Assertions.assertThat;

import dev.gathering.core.card.CardIdentity;
import dev.gathering.core.game.event.GameEvent;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("How big one game may get")
class SessionSizeTest {

    private static final CardIdentity TREASURE = CardIdentity.ofPrinting(new UUID(1, 2), false);

    private final GameSession session = GameFixtures.twoPlayerTable(20);

    @Test
    @DisplayName("tokens are made up to the limit and not past it")
    void tokensStopAtTheLimit() {
        int dealt = session.state().cards().size();
        GameEvent five = new GameEvent.TokenCreated(ALICE, ALICE, TREASURE, 5);

        assertThat(SessionSize.denialFor(session.state(), five, dealt + 5)).isEmpty();
        assertThat(SessionSize.denialFor(session.state(), five, dealt + 4)).isPresent();
    }

    @Test
    @DisplayName("a copy and a written card count as one each")
    void copiesAndPaperCount() {
        int dealt = session.state().cards().size();
        CardInstanceId card = session.state().contents(ALICE, Zone.LIBRARY).get(0);
        for (GameEvent making : List.of(new GameEvent.TokenCopyCreated(ALICE, card, ALICE),
                new GameEvent.PaperCardCreated(ALICE, ALICE, dev.gathering.core.card.PaperStock.BLANK, "goblin"))) {
            assertThat(SessionSize.denialFor(session.state(), making, dealt)).isPresent();
            assertThat(SessionSize.denialFor(session.state(), making, dealt + 1)).isEmpty();
        }
    }

    @Test
    @DisplayName("a game already past the limit still plays")
    void onlyMakingIsRefused() {
        CardInstanceId card = session.state().contents(ALICE, Zone.LIBRARY).get(0);
        assertThat(SessionSize.denialFor(session.state(), new GameEvent.CardsDrawn(ALICE, ALICE, 7), 1)).isEmpty();
        assertThat(SessionSize.denialFor(session.state(), new GameEvent.CardMoved(
                ALICE, card, ZoneRef.of(ALICE, Zone.BATTLEFIELD), Placement.TOP), 1)).isEmpty();
    }

    @Test
    @DisplayName("an order naming more cards than the game has is refused, and a late one is not")
    void madeUpOrdersAreRefused() {
        session.submit(new GameEvent.CardsDrawn(ALICE, ALICE, 7));
        List<CardInstanceId> hand = session.state().contents(ALICE, Zone.HAND);
        List<CardInstanceId> madeUp = IntStream.range(0, 16_000).mapToObj(CardInstanceId::of).toList();

        assertThat(SessionSize.denialFor(session.state(), new GameEvent.HandSorted(ALICE, ALICE, madeUp), 5_000))
                .isPresent();
        assertThat(SessionSize.denialFor(session.state(),
                new GameEvent.LibraryReordered(ALICE, ALICE, List.of(), madeUp), 5_000)).isPresent();
        assertThat(SessionSize.denialFor(session.state(),
                new GameEvent.Surveiled(ALICE, ALICE, madeUp, List.of()), 5_000)).isPresent();

        // Worked out before a card left the hand: one longer than the hand now is.
        session.submit(new GameEvent.CardMoved(ALICE, hand.get(0), ZoneRef.of(ALICE, Zone.BATTLEFIELD), Placement.TOP));
        assertThat(SessionSize.denialFor(session.state(), new GameEvent.HandSorted(ALICE, ALICE, hand), 5_000))
                .isEmpty();
    }
}
