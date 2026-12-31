package dev.gathering.core.ui;

import static org.assertj.core.api.Assertions.assertThat;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import org.junit.jupiter.api.Test;

class CardGridLayoutTest {

    /** The collection's own room at 427 by 240, which is a 1280 by 720 window at GUI scale 3. */
    private static final Rect BOX = new Rect(16, 90, 395, 116);

    private static CardGridLayout of(Rect box, int cards) {
        return CardGridLayout.of(box, CardGridLayout.Reach.NONE, 78, 34, 6, cards);
    }

    @Test
    void aGridThatFitsHasNothingToScrollAndNoBar() {
        CardGridLayout grid = of(BOX, 5);

        assertThat(grid.deepest()).isZero();
        assertThat(grid.scrolls()).isFalse();
        assertThat(grid.scrollbar()).isEqualTo(Rect.NONE);
    }

    @Test
    void aGridThatDoesNotFitScrollsUntilItsLastRowIsWholeAndNoFurther() {
        CardGridLayout grid = of(BOX, 500);
        Rect last = grid.cellAt(499, grid.deepest());

        assertThat(grid.scrolls()).isTrue();
        assertThat(last.bottom()).isEqualTo(BOX.bottom());
        assertThat(grid.within(99999)).isEqualTo(grid.deepest());
        assertThat(grid.within(-5)).isZero();
    }

    @Test
    void aPointIsOnTheCardDrawnThereHoweverFarItIsScrolled() {
        CardGridLayout grid = of(BOX, 500);
        for (int scroll : new int[] {0, 7, grid.rowPitch(), grid.deepest()}) {
            for (int index = grid.firstShowing(scroll); index <= grid.lastShowing(scroll); index++) {
                Rect cell = grid.cellAt(index, scroll);
                int y = Math.clamp((int) cell.centerY(), BOX.y(), BOX.bottom() - 1);
                if (cell.contains((int) cell.centerX(), y)) {
                    assertThat(grid.cardAt((int) cell.centerX(), y, scroll)).isEqualTo(index);
                }
            }
        }
    }

    @Test
    void aCardScrolledOutOfTheBoxCannotBeClickedAboveIt() {
        CardGridLayout grid = of(BOX, 500);
        int scroll = grid.rowPitch() / 2;
        Rect cut = grid.cellAt(0, scroll);

        assertThat(cut.y()).isLessThan(BOX.y());
        assertThat(grid.cardAt((int) cut.centerX(), BOX.y() - 1, scroll)).isEqualTo(-1);
        assertThat(grid.cardAt((int) cut.centerX(), BOX.y(), scroll)).isZero();
    }

    @Test
    void theBarTakesItsColumnFromTheCardsRatherThanSittingOnThem() {
        CardGridLayout grid = of(BOX, 500);

        assertThat(grid.cellAt(grid.columns() - 1, 0).right()).isLessThanOrEqualTo(grid.scrollbar().x());
        assertThat(grid.scrollbar().right()).isEqualTo(BOX.right());
    }

    @Test
    void anEmptyGridHasNoCardUnderAnything() {
        CardGridLayout grid = of(BOX, 0);

        assertThat(grid.lastShowing(0)).isEqualTo(-1);
        assertThat(grid.cardAt(100, 100, 0)).isEqualTo(-1);
    }

    @Property
    void everyCardIsReachableByScrolling(
            @ForAll @IntRange(min = 1, max = 900) int width, @ForAll @IntRange(min = 20, max = 700) int height,
            @ForAll @IntRange(min = 1, max = 3000) int cards) {
        Rect box = new Rect(16, 90, width, height);
        CardGridLayout.Reach reach = new CardGridLayout.Reach(9, 9, 2, 2);
        CardGridLayout grid = CardGridLayout.of(box, reach, 78, 34, 6, cards);

        assertThat(grid.columns()).isPositive();
        assertThat(grid.cardWidth()).isPositive();
        assertThat(grid.firstShowing(0)).isZero();
        assertThat(grid.lastShowing(grid.deepest())).isEqualTo(cards - 1);
        // The rows showing always cover the box: no card is skipped between two neighboring scrolls.
        int scroll = grid.deepest() / 2;
        assertThat(grid.firstShowing(scroll + 1)).isLessThanOrEqualTo(grid.lastShowing(scroll) + 1);
        assertThat(grid.lastShowing(scroll)).isGreaterThanOrEqualTo(grid.firstShowing(scroll));
    }

    @Property
    void aWindowBigEnoughForACardLaysTheFirstRowOutWhole(
            @ForAll @IntRange(min = 60, max = 900) int width, @ForAll @IntRange(min = 60, max = 700) int height,
            @ForAll @IntRange(min = 1, max = 3000) int cards) {
        Rect box = new Rect(16, 90, width, height);
        CardGridLayout.Reach reach = new CardGridLayout.Reach(9, 9, 2, 2);
        CardGridLayout grid = CardGridLayout.of(box, reach, 78, 34, 6, cards);

        for (int index = 0; index < Math.min(cards, grid.columns()); index++) {
            Rect cell = grid.cellAt(index, 0);
            assertThat(cell.x() - reach.left()).isGreaterThanOrEqualTo(box.x());
            assertThat(cell.y() - reach.above()).isGreaterThanOrEqualTo(box.y());
            assertThat(cell.right() + reach.right()).isLessThanOrEqualTo(box.right());
            assertThat(cell.bottom() + reach.below()).isLessThanOrEqualTo(box.bottom());
        }
    }

    @Property
    void aBoxTooSmallForAnythingIsStillLaidOut(
            @ForAll @IntRange(min = 0, max = 40) int width, @ForAll @IntRange(min = 0, max = 40) int height,
            @ForAll @IntRange(min = 0, max = 300) int cards) {
        CardGridLayout grid = CardGridLayout.of(
                new Rect(0, 0, width, height), new CardGridLayout.Reach(9, 9, 2, 2), 78, 34, 6, cards);

        assertThat(grid.columns()).isPositive();
        assertThat(grid.firstShowing(grid.deepest())).isBetween(0, Math.max(0, cards - 1));
        assertThat(grid.lastShowing(grid.deepest())).isLessThan(Math.max(1, cards));
        assertThat(grid.cardAt(1, 1, 0)).isLessThan(Math.max(1, cards));
    }
}
