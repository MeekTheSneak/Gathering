package dev.gathering.core.ui;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class WheelNotchesTest {

    @Test
    @DisplayName("a mouse wheel's notch is one notch, whichever way it goes")
    void wholeNotches() {
        WheelNotches wheel = new WheelNotches();

        assertThat(wheel.turned(1)).isEqualTo(1);
        assertThat(wheel.turned(-1)).isEqualTo(-1);
        assertThat(wheel.turned(3)).isEqualTo(3);
    }

    @Test
    @DisplayName("a trackpad's pieces add up to a notch rather than each being one")
    void piecesAddUp() {
        WheelNotches wheel = new WheelNotches();

        int moved = 0;
        for (int piece = 0; piece < 9; piece++) {
            moved += wheel.turned(-0.25);
        }

        assertThat(moved).isEqualTo(-2);
    }

    @Test
    @DisplayName("turning back forgets the part of a notch already swiped the other way")
    void turningBack() {
        WheelNotches wheel = new WheelNotches();
        wheel.turned(-0.75);

        assertThat(wheel.turned(0.5)).isZero();
        assertThat(wheel.turned(0.5)).isEqualTo(1);
    }

    @Test
    @DisplayName("pixels come out whole, with what was left over owed to the next piece")
    void pixels() {
        WheelNotches wheel = new WheelNotches();

        // Half a pixel at a time, which a cast on each piece turned into nothing at all.
        int moved = 0;
        for (int piece = 0; piece < 10; piece++) {
            moved += wheel.turned(0.01 * 50);
        }

        assertThat(moved).isEqualTo(5);
    }

    @Test
    @DisplayName("a wheel that did not move moves nothing")
    void stillWheel() {
        assertThat(new WheelNotches().turned(0)).isZero();
    }
}
