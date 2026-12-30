package dev.gathering.core.net;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * When something that could not be fetched is worth asking for again, and when to stop asking.
 * <p>A dropped connection, a rate limit and a gateway having a moment all stop being true, so none of them
 * is a reason to give up on a picture until the game is restarted. Asking again on the next frame is no
 * better: each failure waits twice as long as the one before, so a host that is down is left alone, and a
 * thing that has failed every time it is going to be tried is given up on for good.
 * <p>For what is asked for every frame, where the asking is free and the fetch is not. Safe from any
 * thread: a fetcher says what went wrong and the render thread asks whether to try yet.
 * <p>Pure. The time is handed in, so a test does not have to wait for it.
 */
public final class RetryWaits {

    private final long firstMillis;
    private final int mostTries;
    private final Map<String, Long> notBefore = new ConcurrentHashMap<>();
    private final Map<String, Integer> tries = new ConcurrentHashMap<>();

    /**
     * @param firstMillis how long to wait after the first failure, doubling after that
     * @param mostTries   how many failures to put up with before giving up
     */
    public RetryWaits(long firstMillis, int mostTries) {
        this.firstMillis = Math.max(1, firstMillis);
        this.mostTries = Math.max(1, mostTries);
    }

    /** Whether this failed too recently to be asked for again yet. */
    public boolean isWaiting(String what, long nowMillis) {
        Long until = notBefore.get(what);
        return until != null && nowMillis < until;
    }

    /**
     * Records a failure that might not happen next time.
     *
     * @return whether it is worth asking again later; false once it has had all its tries
     */
    public boolean failed(String what, long nowMillis) {
        int gone = tries.merge(what, 1, Integer::sum);
        if (gone >= mostTries) {
            forget(what);
            return false;
        }
        notBefore.put(what, nowMillis + firstMillis * (1L << Math.min(gone - 1, 30)));
        return true;
    }

    /** It came, or it is never going to: either way there is nothing left to wait for. */
    public void forget(String what) {
        notBefore.remove(what);
        tries.remove(what);
    }
}
