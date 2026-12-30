package dev.gathering.core.ui;

import static org.assertj.core.api.Assertions.assertThat;

import net.jqwik.api.ForAll;
import net.jqwik.api.Label;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ChoiceLayoutTest {

    @Test
    @DisplayName("six short answers go two across, all of them on screen and nothing to scroll")
    void sixAnswers() {
        ChoiceLayout layout = ChoiceLayout.of(427, 240, 6, 2);

        assertThat(layout.across()).isEqualTo(2);
        assertThat(layout.rows()).isEqualTo(3);
        assertThat(layout.rowsShown()).isEqualTo(3);
        assertThat(layout.scrollbar()).isEqualTo(Rect.NONE);
    }

    @Test
    @DisplayName("long names stand one to a row while they fit, and two across when they would not")
    void longNames() {
        assertThat(ChoiceLayout.of(427, 240, 4, 1).across()).isEqualTo(1);
        assertThat(ChoiceLayout.of(427, 240, 12, 1).across()).isEqualTo(2);
    }

    @Test
    @DisplayName("two dozen tokens in a small window scroll, with the way out still there")
    void twoDozen() {
        ChoiceLayout layout = ChoiceLayout.of(320, 240, 24, 2);

        assertThat(layout.rows()).isEqualTo(12);
        assertThat(layout.rowsShown()).isLessThan(12);
        assertThat(layout.scrollbar().isEmpty()).isFalse();
        assertThat(layout.cancel().bottom()).isLessThanOrEqualTo(layout.panel().bottom());
    }

    @Test
    @DisplayName("one label too wide for half the panel puts every answer on a row of its own")
    void allOrNone() {
        assertThat(ChoiceLayout.acrossFor(new int[] {30, 40, 50})).isEqualTo(2);
        assertThat(ChoiceLayout.acrossFor(new int[] {30, 120, 50})).isEqualTo(1);
        assertThat(ChoiceLayout.acrossFor(new int[0])).isEqualTo(2);
    }

    @Property
    @Label("every answer on screen, the scrollbar and the way out are inside the panel, and clear of each other")
    void staysInside(
            @ForAll @IntRange(min = 320, max = 1920) int width,
            @ForAll @IntRange(min = 240, max = 1080) int height,
            @ForAll @IntRange(min = 1, max = 200) int answers,
            @ForAll @IntRange(min = 1, max = 2) int wanted) {
        ChoiceLayout layout = ChoiceLayout.of(width, height, answers, wanted);
        Rect panel = layout.panel();

        assertThat(panel.y()).isGreaterThanOrEqualTo(0);
        assertThat(panel.bottom()).isLessThanOrEqualTo(height);
        assertThat(panel.contains(layout.cancel().x(), layout.cancel().bottom() - 1)).isTrue();
        for (int index = 0; index < layout.answersShown(); index++) {
            Rect answer = layout.answerAt(index);
            assertThat(answer.y()).isGreaterThanOrEqualTo(panel.y());
            assertThat(answer.bottom()).isLessThanOrEqualTo(layout.cancel().y());
            assertThat(answer.right()).isLessThanOrEqualTo(panel.right());
            assertThat(answer.overlaps(layout.scrollbar())).isFalse();
        }
        assertThat(layout.answerAt(layout.answersShown())).isEqualTo(Rect.NONE);
    }

    @Property
    @Label("scrolled as far as it goes, the last answer is on screen")
    void reachesTheLast(
            @ForAll @IntRange(min = 240, max = 1080) int height,
            @ForAll @IntRange(min = 1, max = 200) int answers) {
        ChoiceLayout layout = ChoiceLayout.of(427, height, answers, 2);
        int deepest = ListScroll.within(Integer.MAX_VALUE, layout.rows(), layout.rowsShown());

        assertThat(deepest * layout.across() + layout.answersShown()).isGreaterThanOrEqualTo(answers);
        assertThat(deepest * layout.across()).isLessThan(answers);
    }
}
