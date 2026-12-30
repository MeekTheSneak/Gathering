package dev.gathering.core.net;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What a server remembers of what it fetched, and for how long. */
class KeptAnswersTest {

    private long now = 1_000;

    private final KeptAnswers<String> answers = new KeptAnswers<>(() -> now);

    @Test
    @DisplayName("a whole answer is kept for as long as the server is up")
    void aWholeAnswerStands() {
        answers.keep("blb", "every pack", false);

        now += 365L * 24 * 60 * 60 * 1000;
        assertThat(answers.get("blb")).contains("every pack");
        assertThat(answers.get("dsk")).isEmpty();
    }

    @Test
    @DisplayName("a short one stands for a few minutes and is then asked for again")
    void aShortAnswerIsAskedForAgain() {
        // One companion file that would not come used to leave a set without its set boosters until the
        // server was restarted.
        answers.keep("woe", "all but the set booster", true);

        now += KeptAnswers.ASKED_AGAIN_AFTER_MILLIS - 1;
        assertThat(answers.get("woe")).contains("all but the set booster");
        now += 1;
        assertThat(answers.get("woe")).isEmpty();

        answers.keep("woe", "every pack", false);
        now += KeptAnswers.ASKED_AGAIN_AFTER_MILLIS;
        assertThat(answers.get("woe")).contains("every pack");
    }
}
