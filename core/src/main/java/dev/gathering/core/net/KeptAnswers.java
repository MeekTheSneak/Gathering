package dev.gathering.core.net;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Answers put together out of files fetched from somewhere else, kept so nobody waits for one twice.
 * <p>Most are kept until there are too many: what a released set holds does not change while a server is
 * up, but a server that offers every set ever printed is one shop away from holding six hundred of them,
 * each a few megabytes, for as long as it runs. The one asked for longest ago goes first, and its file is
 * still on the disk, so getting it back is a read and not a download. An answer
 * that came out short because one of its files would not come is not one of those, and keeping it the
 * same way made one bad minute last until the next restart. It is kept for a while all the same, rather
 * than thrown away - a host that is down would otherwise be asked, and waited for, by everybody who
 * opened a pack until it came back.
 * <p>Safe from any thread.
 */
public final class KeptAnswers<T> {

    /** How long an answer worth asking for again stands before the next caller asks. */
    public static final long ASKED_AGAIN_AFTER_MILLIS = 5L * 60 * 1000;

    /** An answer and when it stops standing, or null for one that does not. */
    private record Kept<T>(T answer, Long until) {
    }

    /** In the order they were last asked for, the longest ago first. Only ever touched holding this lock. */
    private final Map<String, Kept<T>> kept;
    private final RateLimiter.Clock clock;

    /** @param most how many are held at once */
    public KeptAnswers(RateLimiter.Clock clock, int most) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.kept = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Kept<T>> eldest) {
                return size() > Math.max(1, most);
            }
        };
    }

    /** The answer kept for this, or empty where nothing is or it is time to ask again. */
    public synchronized Optional<T> get(String key) {
        Kept<T> found = kept.get(key);
        return found == null || (found.until() != null && clock.currentTimeMillis() >= found.until())
                ? Optional.empty() : Optional.of(found.answer());
    }

    /**
     * Keeps an answer.
     *
     * @param worthAskingAgain whether this one came out short of something that may come later
     */
    public synchronized void keep(String key, T answer, boolean worthAskingAgain) {
        kept.put(key, new Kept<>(answer,
                worthAskingAgain ? clock.currentTimeMillis() + ASKED_AGAIN_AFTER_MILLIS : null));
    }
}
