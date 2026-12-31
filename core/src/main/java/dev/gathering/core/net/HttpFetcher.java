package dev.gathering.core.net;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;

/**
 * The manners every outbound request in this mod is made with.
 * <p>One request at a time behind a {@link RateLimiter}, a bounded number of attempts, a
 * backoff that doubles between them, and one rule about which failures are worth trying
 * again: a 429 or a 5xx is the far end having a moment, while a 404 is an answer and a 400 is
 * this mod's mistake. A 429 also holds the limiter itself back, so the other threads asking
 * the same place slow down rather than earning one of their own - and for as long as it said, with
 * nothing sent to it meanwhile, though nobody is made to sit through all of a long one. Interruption
 * is honored rather than swallowed, because these calls sit on a pool that gets shut down when a
 * world closes.
 * <p>Here rather than inside one API's client because the mod talks to three different places
 * - card data, deck sites, collation - and being a good citizen at all of them should not be
 * three copies of the same loop drifting apart.
 * <p>This blocks. It is pure core with an injected transport, so it knows nothing about
 * threads; keeping it off every game thread is the adapter layer's job.
 */
public final class HttpFetcher {

    public static final int DEFAULT_MAX_ATTEMPTS = 4;
    public static final long DEFAULT_BACKOFF_MILLIS = 500L;

    /**
     * How many tries a place gets that could not even be connected to.
     * <p>Two, not four. The waits between tries are for a far end having a moment, and there is no far end
     * here: a server with no network spent the better part of a minute on each thing it asked for, one after
     * another, before anybody holding a pack was told anything. One more try is for a connection that
     * dropped just then.
     */
    static final int MOST_UNREACHED = 2;

    /** "You are asking too often." Not a failure of this request, but of the rate. */
    private static final int TOO_MANY = 429;

    /**
     * The longest one attempt waits for a far end that has asked to be left alone, however long it asks for.
     * <p>Five seconds, not thirty. Every other request to the same place waits too - and opening one pack
     * is a set read a page at a time, so a generous Retry-After honoured four times over turned into
     * minutes of nothing. The owner said packs were taking for ever. Five seconds is long enough to be a
     * real pause and short enough that four of them is still a wait somebody will sit through.
     * <p>What happens past that is the other half of it. It used to be another try, turned away again: at
     * five, ten and fifteen seconds into a thirty-second lockout, which is what Scryfall's rules call
     * continuing to overload it and answer with a ban. Now an attempt that comes up while the place is
     * still to be left alone is spent without anything being sent.
     */
    static final long LONGEST_WAIT_MILLIS = 5_000L;

    /** As far as the pause doubles, so a long outage does not become a long sleep. */
    private static final int DOUBLINGS = 4;

    private final HttpTransport transport;
    private final RateLimiter rateLimiter;
    private final int maxAttempts;
    private final long backoffMillis;
    private final RateLimiter.Sleeper sleeper;

    public HttpFetcher(HttpTransport transport, RateLimiter rateLimiter) {
        this(transport, rateLimiter, DEFAULT_MAX_ATTEMPTS, DEFAULT_BACKOFF_MILLIS, Thread::sleep);
    }

    public HttpFetcher(
            HttpTransport transport,
            RateLimiter rateLimiter,
            int maxAttempts,
            long backoffMillis,
            RateLimiter.Sleeper sleeper) {
        this.transport = Objects.requireNonNull(transport, "transport");
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter");
        this.maxAttempts = Math.max(1, maxAttempts);
        this.backoffMillis = Math.max(0, backoffMillis);
        this.sleeper = Objects.requireNonNull(sleeper, "sleeper");
    }

    /**
     * @param description what this request is for, in words that can go in front of a person
     */
    public HttpTransport.HttpReply get(String url, Map<String, String> headers, String description)
            throws IOException {
        return get(url, headers, description, 0L);
    }

    /** @param intervalMillis how far apart requests like this one go, where the limiter's own is too close */
    public HttpTransport.HttpReply get(
            String url, Map<String, String> headers, String description, long intervalMillis) throws IOException {
        String asking = url;
        for (int hop = 0; ; hop++) {
            String now = asking;
            HttpTransport.HttpReply reply =
                    send(() -> transport.get(now, headers), description, intervalMillis, true);
            if (!reply.isRedirect()) {
                return reply;
            }
            // Followed on the same host and scheme only. MTGJSON moved Conflux from CON.json to CON_.json -
            // CON is a name Windows will not give a file - and the move was a failure, so Shards of Alara
            // packs lost their companion set. Another host is not followed: every address this fetcher
            // is given was chosen, and a reply does not get to choose a different one.
            String next = hop < MOST_REDIRECTS ? sameHost(now, reply.location()) : null;
            if (next == null) {
                throw new FetchException(description + " returned HTTP " + reply.status() + " to "
                        + reply.location() + ", which is not followed", reply.status());
            }
            asking = next;
        }
    }

    /** How many moves one request follows before the move itself is the answer. */
    static final int MOST_REDIRECTS = 3;

    /** Where a redirect points, resolved against the request, if it is the same scheme and host; else null. */
    static String sameHost(String from, String location) {
        try {
            java.net.URI base = java.net.URI.create(from);
            java.net.URI target = base.resolve(location);
            return base.getScheme() != null && base.getScheme().equalsIgnoreCase(target.getScheme())
                    && base.getHost() != null && base.getHost().equalsIgnoreCase(target.getHost())
                    && portOf(base) == portOf(target)
                    ? target.toString() : null;
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    /**
     * The port an address is really asking for, with the scheme's own filled in where it is unwritten.
     * <p>An address that spells its default port out is the same origin as one that leaves it off, and
     * comparing the two as written refused exactly the move this follows: a request to mtgjson.com sent
     * on to {@code https://mtgjson.com:443/...} compared -1 against 443 and was thrown out.
     */
    private static int portOf(java.net.URI address) {
        if (address.getPort() >= 0) {
            return address.getPort();
        }
        String scheme = address.getScheme() == null ? "" : address.getScheme().toLowerCase(java.util.Locale.ROOT);
        return switch (scheme) {
            case "https" -> 443;
            case "http" -> 80;
            default -> -1;
        };
    }

    public HttpTransport.HttpReply post(
            String url, String body, Map<String, String> headers, String description, long intervalMillis)
            throws IOException {
        return send(() -> transport.post(url, body, headers), description, intervalMillis, false);
    }

    private HttpTransport.HttpReply send(
            Request request, String description, long intervalMillis, boolean followsMoves) throws IOException {
        IOException lastFailure = null;
        int unreached = 0;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            long stillHeldOff;
            try {
                stillHeldOff = rateLimiter.acquire(intervalMillis, LONGEST_WAIT_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new FetchException("Interrupted before " + description, e);
            }
            if (stillHeldOff > 0) {
                lastFailure = new FetchException(description + " was not sent, because the last request was"
                        + " answered HTTP 429 and there are " + (stillHeldOff + 999) / 1000
                        + " seconds left to wait", TOO_MANY);
                if (attempt < maxAttempts) {
                    sleepFor(LONGEST_WAIT_MILLIS, description);
                }
                continue;
            }

            HttpTransport.HttpReply reply;
            try {
                reply = request.send();
            } catch (IOException e) {
                lastFailure = new FetchException(description + " failed", e);
                if (neverGotThere(e) && ++unreached >= MOST_UNREACHED) {
                    throw lastFailure;
                }
                backoff(attempt, description);
                continue;
            }

            if (reply.isSuccess() || reply.status() == 404 || (followsMoves && reply.isRedirect())) {
                return reply;
            }
            if (!reply.isRetryable()) {
                throw new FetchException(
                        description + " returned HTTP " + reply.status(), reply.status());
            }
            lastFailure = new FetchException(
                    description + " returned HTTP " + reply.status(), reply.status());
            if (reply.status() == TOO_MANY) {
                // Everything else waiting on this limiter waits too. Retrying this one page
                // while the other nine carry on at full speed earns nine more of these.
                //
                // And for as long as the far end asked, when it says: a Retry-After is the server
                // telling us exactly how long it wants, and our own doubling was regularly shorter
                // than that - which is asking again too soon by definition.
                long asked = Math.max(pauseAfter(attempt), reply.retryAfterMillis());
                rateLimiter.holdOff(asked);
                if (asked <= LONGEST_WAIT_MILLIS) {
                    sleepFor(asked, description);
                }
                continue;
            }
            backoff(attempt, description);
        }
        throw lastFailure != null
                ? lastFailure
                : new FetchException(description + " failed after " + maxAttempts + " attempts", -1);
    }

    /** Whether a request failed because the place could not be found or connected to at all. */
    private static boolean neverGotThere(IOException failure) {
        return failure instanceof java.net.ConnectException
                || failure instanceof java.net.UnknownHostException
                || failure instanceof java.net.NoRouteToHostException
                || failure instanceof java.net.http.HttpConnectTimeoutException;
    }

    /**
     * How long to wait before the next attempt: doubling, rather than adding.
     * <p>Three tries five hundred milliseconds apart is not long enough for a far end that
     * has asked to be left alone - it is barely longer than the burst that annoyed it. The
     * doubling stops after a few, because past that the mod is not being throttled, it is
     * down, and a player waiting on a card list would rather hear so.
     */
    private long pauseAfter(int attempt) {
        return backoffMillis << Math.min(DOUBLINGS, Math.max(0, attempt - 1));
    }

    /** Waits this long, or gives up if the wait is interrupted. */
    private void sleepFor(long millis, String description) throws FetchException {
        if (millis <= 0) {
            return;
        }
        try {
            sleeper.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FetchException("Interrupted while waiting to retry " + description, e);
        }
    }

    private void backoff(int attempt, String description) throws FetchException {
        if (attempt >= maxAttempts) {
            return;
        }
        try {
            sleeper.sleep(pauseAfter(attempt));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FetchException(
                    "Interrupted while backing off before retrying " + description, e);
        }
    }

    @FunctionalInterface
    private interface Request {
        HttpTransport.HttpReply send() throws IOException;
    }
}
