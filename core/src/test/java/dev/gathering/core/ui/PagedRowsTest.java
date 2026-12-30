package dev.gathering.core.ui;

import static org.assertj.core.api.Assertions.assertThat;

import dev.gathering.core.ui.PagedRows.Ask;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PagedRowsTest {

    private static final int PAGE = 10;

    private final PagedRows<String> rows = new PagedRows<>(PAGE);
    /** What the far end is holding. */
    private final List<String> all = new ArrayList<>();
    private long now;

    @BeforeEach
    void twentyFiveCards() {
        for (int index = 0; index < 25; index++) {
            all.add("card " + index);
        }
        rows.restart();
    }

    /** Answers one ask the way the server does: a page past the end is the last page. */
    private boolean answer(Ask ask) {
        int last = Math.max(0, (all.size() - 1) / PAGE);
        int page = Math.min(ask.page(), last);
        return rows.answered(ask.revision(), page, all.size(),
                all.subList(page * PAGE, Math.min(all.size(), (page + 1) * PAGE)));
    }

    private Optional<Ask> next(int first, int last) {
        return rows.next(first, last, now);
    }

    @Test
    void theFirstThingAskedForIsTheTopPage() {
        assertThat(next(0, -1).orElseThrow().page()).isZero();
    }

    @Test
    void oneQuestionAtATime() {
        assertThat(next(0, -1)).isPresent();
        assertThat(next(0, -1)).isEmpty();
    }

    @Test
    void anAnswerIsReadBackByItsPlaceInTheWholeList() {
        answer(next(0, -1).orElseThrow());

        assertThat(rows.count()).isEqualTo(25);
        assertThat(rows.at(3)).contains("card 3");
        assertThat(rows.at(12)).isEmpty();

        answer(next(8, 14).orElseThrow());
        assertThat(rows.at(12)).contains("card 12");
    }

    @Test
    void whatIsInViewIsAskedForBeforeWhatIsBelowIt() {
        answer(next(0, -1).orElseThrow());

        assertThat(next(20, 24).orElseThrow().page()).isEqualTo(2);
    }

    @Test
    void thePageBelowIsFetchedBeforeItIsScrolledTo() {
        answer(next(0, -1).orElseThrow());

        Ask ahead = next(0, 5).orElseThrow();
        assertThat(ahead.page()).isEqualTo(1);
        answer(ahead);
        // And no further than one page on: a collection of ten thousand is not walked to the end by opening it.
        assertThat(next(0, 5)).isEmpty();
    }

    @Test
    void anAnswerThatNeverComesIsAskedForAgain() {
        next(0, -1);
        now += PagedRows.GIVES_UP_AFTER - 1;
        assertThat(next(0, -1)).isEmpty();
        now += 1;
        assertThat(next(0, -1)).isPresent();
    }

    @Test
    void aNewQuestionKeepsTheOldAnswerUpUntilItsOwnArrives() {
        answer(next(0, -1).orElseThrow());
        all.clear();
        all.add("the one found");
        rows.restart();

        assertThat(rows.at(3)).contains("card 3");
        assertThat(answer(next(0, 5).orElseThrow())).isTrue();
        assertThat(rows.count()).isEqualTo(1);
        assertThat(rows.at(0)).contains("the one found");
        assertThat(rows.at(3)).isEmpty();
    }

    @Test
    void anAnswerToTheLastQuestionIsNotTheAnswerToThisOne() {
        Ask old = next(0, -1).orElseThrow();
        rows.restart();

        assertThat(answer(old)).isFalse();
        assertThat(rows.count()).isZero();
    }

    @Test
    void aCardTakenIsStillDrawnUntilThePageComesBackWithoutIt() {
        answer(next(0, -1).orElseThrow());
        all.remove(0);
        rows.changed();

        assertThat(rows.at(0)).contains("card 0");
        Ask again = next(0, 5).orElseThrow();
        assertThat(again.page()).isZero();
        assertThat(answer(again)).isFalse();
        assertThat(rows.at(0)).contains("card 1");
        assertThat(rows.count()).isEqualTo(24);
    }

    @Test
    void anAnswerFromBeforeTheChangeIsShownButNotBelieved() {
        answer(next(0, -1).orElseThrow());
        Ask before = next(0, 5).orElseThrow();
        rows.changed();
        answer(before);

        // Both pages are asked for again: one was answered before the change and the other was read before it.
        assertThat(rows.at(12)).contains("card 12");
        Ask top = next(0, 5).orElseThrow();
        assertThat(top.page()).isZero();
        answer(top);
        assertThat(next(0, 5).orElseThrow().page()).isEqualTo(1);
    }

    @Test
    void somebodyElseTakingACardAsksForTheOtherPagesAgain() {
        answer(next(0, -1).orElseThrow());
        all.remove(0);
        answer(next(8, 14).orElseThrow());

        // The count moved, so the top page is out of date though nothing here changed it.
        assertThat(rows.count()).isEqualTo(24);
        assertThat(next(8, 14).orElseThrow().page()).isZero();
    }

    @Test
    void aListThatShrankPastWhereItWasBeingReadGivesItsLastPage() {
        answer(next(0, -1).orElseThrow());
        Ask third = next(20, 24).orElseThrow();
        while (all.size() > 4) {
            all.remove(all.size() - 1);
        }
        answer(third);

        assertThat(rows.count()).isEqualTo(4);
        assertThat(rows.at(20)).isEmpty();
        assertThat(rows.at(3)).contains("card 3");
        assertThat(next(0, 3)).isEmpty();
    }

    @Test
    void onePageCanBeAskedForAgainOnItsOwn() {
        answer(next(0, -1).orElseThrow());
        answer(next(0, 5).orElseThrow());
        assertThat(next(0, 5)).isEmpty();

        rows.lookAgain(14);
        assertThat(next(0, 14).orElseThrow().page()).isEqualTo(1);
    }

    @Test
    void theSameQuestionAnsweredAgainMeansTheOrderMayHaveMoved() {
        Ask top = next(0, -1).orElseThrow();
        answer(top);
        Ask second = next(0, 5).orElseThrow();
        answer(second);
        assertThat(next(0, 5)).isEmpty();

        // The server has read more of the names since, so what it was sorting by is not what it was. As many
        // cards as before, in another order: the count alone would say nothing had happened.
        java.util.Collections.reverse(all);
        assertThat(answer(second)).isFalse();
        assertThat(rows.at(12)).contains("card 12");
        assertThat(rows.at(10)).contains("card 14");
        assertThat(rows.at(3)).contains("card 3");

        Ask again = next(0, 5).orElseThrow();
        assertThat(again.page()).isZero();
        answer(again);
        assertThat(rows.at(3)).contains("card 21");
        // And it ends there: the page that came twice is as new as the one just read.
        assertThat(next(0, 5)).isEmpty();
    }

    @Test
    void anAnswerComingTwiceDoesNotSendTheScreenBackToTheTop() {
        Ask top = next(0, -1).orElseThrow();
        assertThat(answer(top)).isTrue();
        all.add("card nobody had named");

        assertThat(answer(top)).isFalse();
        assertThat(rows.count()).isEqualTo(26);
    }

    @Test
    void anEmptyAnswerIsAnAnswer() {
        all.clear();
        answer(next(0, -1).orElseThrow());

        assertThat(rows.count()).isZero();
        assertThat(rows.answered()).isTrue();
        assertThat(next(0, -1)).isEmpty();
    }
}
