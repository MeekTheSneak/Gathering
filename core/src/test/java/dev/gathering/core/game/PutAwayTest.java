package dev.gathering.core.game;

import static dev.gathering.core.game.GameFixtures.ALICE;
import static dev.gathering.core.game.GameFixtures.BOB;
import static org.assertj.core.api.Assertions.assertThat;

import dev.gathering.core.game.event.GameEvent;
import dev.gathering.core.game.visibility.CardView;
import dev.gathering.core.game.visibility.Viewer;
import dev.gathering.core.game.visibility.VisibilityRules;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

@DisplayName("A card going back into a hand or a library")
class PutAwayTest {

    private final GameSession session = GameFixtures.twoPlayerTable(20);

    @ParameterizedTest
    @EnumSource(value = Zone.class, names = {"HAND", "LIBRARY"})
    @DisplayName("leaves everything that was done to it behind")
    void itComesBackClean(Zone into) {
        CardInstanceId card = markedCreature();

        move(card, into);

        CardInstance after = session.state().requireCard(card);
        assertThat(after.tapped()).isFalse();
        assertThat(after.counters()).isEmpty();
        assertThat(after.writtenOn()).isEmpty();
        assertThat(after.writtenStrength()).isEmpty();
        assertThat(after.frozen()).isFalse();
        assertThat(after.turnedOver()).isFalse();
    }

    @Test
    @DisplayName("cannot be known by what it was wearing when it is next played face down")
    void nothingFollowsItThroughTheLibrary() {
        CardInstanceId card = markedCreature();
        move(card, Zone.LIBRARY);
        session.submit(new GameEvent.LibraryShuffled(ALICE, ALICE));
        session.submit(new GameEvent.CardsDrawn(ALICE, ALICE, session.state().contents(ALICE, Zone.LIBRARY).size()));

        playFaceDown(card);

        CardView.Anonymous seen = asBobSeesIt();
        assertThat(seen.tapped()).isFalse();
        assertThat(seen.counters()).isEmpty();
        assertThat(seen.note()).isNull();
        assertThat(seen.strength()).isNull();
        assertThat(seen.frozen()).isFalse();
    }

    @Test
    @DisplayName("wears a new marker the next time it is face down")
    void theMarkerDoesNotSurviveAShuffle() {
        session.submit(new GameEvent.CardsDrawn(ALICE, ALICE, 1));
        CardInstanceId card = session.state().contents(ALICE, Zone.HAND).get(0);
        playFaceDown(card);
        MarkerId before = asBobSeesIt().marker();

        move(card, Zone.LIBRARY);
        assertThat(session.state().requireCard(card).isFaceDown()).isFalse();
        session.submit(new GameEvent.CardsDrawn(ALICE, ALICE, 20));
        playFaceDown(card);

        assertThat(asBobSeesIt().marker()).isNotEqualTo(before);
    }

    @Test
    @DisplayName("stays face down when it is somebody else's")
    void aStolenMorphStaysUnread() {
        session.submit(new GameEvent.CardsDrawn(BOB, BOB, 1));
        CardInstanceId morph = session.state().contents(BOB, Zone.HAND).get(0);
        session.submit(new GameEvent.CardFacingSet(BOB, morph, Facing.FACE_DOWN));
        session.submit(new GameEvent.CardMoved(BOB, morph, ZoneRef.of(ALICE, Zone.BATTLEFIELD), Placement.TOP));

        session.submit(new GameEvent.ZoneMoved(
                ALICE, ALICE, Zone.BATTLEFIELD, ZoneRef.of(ALICE, Zone.HAND), Placement.TOP));

        assertThat(session.state().locationOf(morph)).contains(ZoneRef.of(ALICE, Zone.HAND));
        assertThat(session.state().requireCard(morph).isFaceDown()).isTrue();
    }

    @Test
    @DisplayName("keeps a note written on it while it is already there")
    void aNoteInTheHandStays() {
        session.submit(new GameEvent.CardsDrawn(ALICE, ALICE, 2));
        List<CardInstanceId> hand = session.state().contents(ALICE, Zone.HAND);
        session.submit(new GameEvent.CardNoted(ALICE, hand.get(0), "hold for turn four"));

        move(hand.get(0), Zone.HAND);

        assertThat(session.state().requireCard(hand.get(0)).writtenOn()).contains("hold for turn four");
    }

    /** A card of Alice's on the battlefield with something of every kind done to it. */
    private CardInstanceId markedCreature() {
        session.submit(new GameEvent.CardsDrawn(ALICE, ALICE, 1));
        CardInstanceId card = session.state().contents(ALICE, Zone.HAND).get(0);
        move(card, Zone.BATTLEFIELD);
        session.submit(new GameEvent.CardTapSet(BOB, card, true));
        session.submit(new GameEvent.CounterChanged(BOB, card, CardInstance.Counters.PLUS_ONE_PLUS_ONE, 2));
        session.submit(new GameEvent.CardNoted(BOB, card, "bob was here"));
        session.submit(new GameEvent.CardStrengthSet(BOB, card, "7/7"));
        session.submit(new GameEvent.CardFrozen(BOB, card, true));
        session.submit(new GameEvent.CardTurnedOver(ALICE, card, true));
        CardInstance marked = session.state().requireCard(card);
        assertThat(marked.tapped() && marked.frozen() && marked.turnedOver()).isTrue();
        assertThat(marked.counters()).isNotEmpty();
        return card;
    }

    private void move(CardInstanceId card, Zone into) {
        session.submit(new GameEvent.CardMoved(ALICE, card, ZoneRef.of(ALICE, into), Placement.TOP));
    }

    private void playFaceDown(CardInstanceId card) {
        session.submit(new GameEvent.CardFacingSet(ALICE, card, Facing.FACE_DOWN));
        move(card, Zone.BATTLEFIELD);
    }

    private CardView.Anonymous asBobSeesIt() {
        List<CardView> down = VisibilityRules.viewFor(session.state(), new Viewer.Seated(BOB), List.of())
                .seat(ALICE).zone(Zone.BATTLEFIELD).cards();
        assertThat(down).hasSize(1);
        return (CardView.Anonymous) down.get(0);
    }
}
