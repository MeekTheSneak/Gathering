package dev.gathering.core.ui;

import static org.assertj.core.api.Assertions.assertThat;

import net.jqwik.api.ForAll;
import net.jqwik.api.Label;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The keyboard's way of tearing a pack.
 * <p>The one thing it must never do is leave somebody with a pack half torn and nothing left to press, so
 * what is asked here is that it always opens, whatever the pack and however fast the window is drawn.
 */
class PackPullTest {

    /** A pack's height over its width, as the screen draws it. */
    private static final float TALLNESS = 1.7f;

    /** How long anybody should have to watch it for. */
    private static final float MOST_SECONDS = 4f;

    @Property(tries = 200)
    @Label("it opens every pack, at any frame rate")
    void alwaysOpens(@ForAll @LongRange(min = -9999, max = 9999) long seed,
            @ForAll @IntRange(min = 10, max = 240) int framesASecond) {
        PackCloth cloth = new PackCloth(seed);
        PackPull pull = new PackPull();
        assertThat(pull.begin(cloth, TALLNESS)).isTrue();

        float since = 1f / framesASecond;
        float gone = 0f;
        while (!cloth.isOpen() && gone < MOST_SECONDS) {
            pull.advance(cloth, since);
            cloth.advance(since);
            gone += since;
        }

        assertThat(cloth.isOpen()).as("torn %s after %s seconds", cloth.torn(), gone).isTrue();
    }

    @Test
    @DisplayName("it takes long enough to be seen tearing")
    void isNotInstant() {
        PackCloth cloth = new PackCloth(99L);
        PackPull pull = new PackPull();
        pull.begin(cloth, TALLNESS);
        for (int frame = 0; frame < 15; frame++) {
            pull.advance(cloth, 1f / 60f);
            cloth.advance(1f / 60f);
        }

        assertThat(cloth.isOpen()).isFalse();
        assertThat(pull.isPulling()).isTrue();
    }

    @Test
    @DisplayName("it lets go once the pack is open, and will not take hold of it again")
    void letsGoWhenOpen() {
        PackCloth cloth = new PackCloth(99L);
        PackPull pull = new PackPull();
        pull.begin(cloth, TALLNESS);
        for (int frame = 0; frame < 600; frame++) {
            pull.advance(cloth, 1f / 60f);
            cloth.advance(1f / 60f);
        }

        assertThat(pull.isPulling()).isFalse();
        assertThat(cloth.isHeld()).isFalse();
        assertThat(pull.begin(cloth, TALLNESS)).isFalse();
    }

    @Test
    @DisplayName("a wrapper let go of half way can be taken hold of again")
    void canStartAgain() {
        PackCloth cloth = new PackCloth(99L);
        PackPull pull = new PackPull();
        pull.begin(cloth, TALLNESS);
        pull.advance(cloth, 1f / 60f);
        cloth.letGo();
        pull.advance(cloth, 1f / 60f);

        assertThat(pull.isPulling()).isFalse();
        assertThat(pull.begin(cloth, TALLNESS)).isTrue();
    }

    @Test
    @DisplayName("stopped, it leaves the wrapper where a hand on the mouse has it")
    void stopsForAHand() {
        PackCloth cloth = new PackCloth(99L);
        PackPull pull = new PackPull();
        pull.begin(cloth, TALLNESS);
        cloth.grab(0.5f, 0.05f, TALLNESS);
        pull.stop();
        int before = cloth.linksLeft();
        for (int frame = 0; frame < 300; frame++) {
            pull.advance(cloth, 1f / 60f);
            cloth.advance(1f / 60f);
        }

        assertThat(cloth.linksLeft()).isEqualTo(before);
        assertThat(cloth.isHeld()).isTrue();
    }
}
