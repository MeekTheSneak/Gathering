package dev.gathering.core.net;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RetryWaitsTest {

    private static final long NOW = 1_000_000L;

    @Test
    @DisplayName("a first failure waits its first wait and is then asked for again")
    void waitsAndTriesAgain() {
        RetryWaits waits = new RetryWaits(2_000, 5);

        assertThat(waits.isWaiting("neo", NOW)).isFalse();
        assertThat(waits.failed("neo", NOW)).isTrue();

        assertThat(waits.isWaiting("neo", NOW + 1_999)).isTrue();
        assertThat(waits.isWaiting("neo", NOW + 2_000)).isFalse();
    }

    @Test
    @DisplayName("each failure waits twice as long as the last")
    void doubles() {
        RetryWaits waits = new RetryWaits(2_000, 5);
        waits.failed("neo", NOW);
        waits.failed("neo", NOW);

        assertThat(waits.isWaiting("neo", NOW + 3_999)).isTrue();
        assertThat(waits.isWaiting("neo", NOW + 4_000)).isFalse();
    }

    @Test
    @DisplayName("one that fails every time is given up on")
    void givesUp() {
        RetryWaits waits = new RetryWaits(2_000, 3);

        assertThat(waits.failed("neo", NOW)).isTrue();
        assertThat(waits.failed("neo", NOW)).isTrue();
        assertThat(waits.failed("neo", NOW)).isFalse();
    }

    @Test
    @DisplayName("one that came is forgotten, so a later failure starts from the first wait")
    void forgotten() {
        RetryWaits waits = new RetryWaits(2_000, 3);
        waits.failed("neo", NOW);
        waits.failed("neo", NOW);
        waits.forget("neo");

        assertThat(waits.isWaiting("neo", NOW)).isFalse();
        assertThat(waits.failed("neo", NOW)).isTrue();
        assertThat(waits.isWaiting("neo", NOW + 2_000)).isFalse();
    }

    @Test
    @DisplayName("one thing's failures say nothing about another's")
    void separate() {
        RetryWaits waits = new RetryWaits(2_000, 3);
        waits.failed("neo", NOW);

        assertThat(waits.isWaiting("dmu", NOW)).isFalse();
    }
}
