package dev.gathering.core.net;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The manners every outbound request is made with, when the far end is not having a good day.
 * <p>Reported from a real session: "GET /cards/search?...&page=3&q=set%3Aeoe returned HTTP
 * 429", after which a whole set was quietly left out of the archive. Three tries five hundred
 * milliseconds apart is barely longer than the burst that earned the 429 in the first place,
 * and backing off one request while the other threads carried on at full speed earned more.
 */
class HttpFetcherTest {

    private static final Map<String, String> NO_HEADERS = Map.of();

    @Test
    @DisplayName("a 429 holds the whole limiter back, not just this request")
    void beingAskedToSlowDownSlowsEverythingDown() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport()
                .reply(429, "")
                .reply(200, "here you go");
        Held limiter = new Held();
        List<Long> slept = new ArrayList<>();

        HttpFetcher fetcher = new HttpFetcher(
                transport, limiter.limiter, 4, 500L, slept::add);
        assertThat(fetcher.get("http://x/y", NO_HEADERS, "a card").body())
                .isEqualTo("here you go");

        assertThat(limiter.heldFor)
                .describedAs("the next request through the limiter was not held off at all")
                .containsExactly(500L);
        assertThat(slept).containsExactly(500L);
    }

    @Test
    @DisplayName("a place that cannot be connected to is tried twice and not four times")
    void aPlaceThatIsNotThereIsNotWaitedFor() {
        FakeHttpTransport transport = new FakeHttpTransport()
                .failWith(new java.net.ConnectException("no network"))
                .failWith(new java.net.UnknownHostException("api.example"));
        List<Long> slept = new ArrayList<>();

        HttpFetcher fetcher = new HttpFetcher(transport, new Held().limiter, 4, 500L, slept::add);
        assertThatThrownBy(() -> fetcher.get("http://x/y", NO_HEADERS, "a card"))
                .isInstanceOf(FetchException.class);
        assertThat(transport.requestCount()).isEqualTo(2);
        assertThat(slept).containsExactly(500L);
    }

    @Test
    @DisplayName("a connection that drops part way is still tried as often as ever")
    void aDroppedConnectionIsTriedAgain() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport()
                .failWith(new java.net.SocketException("reset"))
                .failWith(new java.net.SocketException("reset"))
                .failWith(new java.net.SocketException("reset"))
                .reply(200, "at last");

        HttpFetcher fetcher = new HttpFetcher(transport, new Held().limiter, 4, 500L, millis -> { });
        assertThat(fetcher.get("http://x/y", NO_HEADERS, "a card").body()).isEqualTo("at last");
    }

    @Test
    @DisplayName("the wait doubles rather than adding, so a slow far end gets real room")
    void theWaitDoubles() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport()
                .reply(429, "").reply(429, "").reply(429, "").reply(200, "at last");
        Held limiter = new Held();
        List<Long> slept = new ArrayList<>();

        HttpFetcher fetcher = new HttpFetcher(transport, limiter.limiter, 4, 500L, slept::add);
        assertThat(fetcher.get("http://x/y", NO_HEADERS, "a card").body()).isEqualTo("at last");

        assertThat(slept).containsExactly(500L, 1_000L, 2_000L);
        assertThat(limiter.heldFor).containsExactly(500L, 1_000L, 2_000L);
    }

    /**
     * The owner could not open packs at all for a while: "that pack could not be opened. HTTP 429".
     * <p>Scryfall says how long it wants to be left alone and the mod was not listening - it waited its
     * own five hundred milliseconds and asked again, which is asking too soon by definition, and four
     * attempts of that is a pack that cannot be opened.
     */
    @Test
    @DisplayName("a far end that says how long to wait is waited on for that long")
    void theFarEndSaysHowLongToWait() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport()
                .reply(429, "", 3_000L)
                .reply(200, "at last");
        Held limiter = new Held();
        List<Long> slept = new ArrayList<>();

        HttpFetcher fetcher = new HttpFetcher(transport, limiter.limiter, 4, 500L, slept::add);
        assertThat(fetcher.get("http://x/y", NO_HEADERS, "a card").body()).isEqualTo("at last");

        // Three seconds, because that is what was asked for - not the five hundred we would have chosen.
        assertThat(slept).containsExactly(3_000L);
        assertThat(limiter.heldFor).containsExactly(3_000L);
    }

    /**
     * Scryfall locks an address out for thirty seconds, and bans one that goes on asking.
     * <p>Nobody is made to wait thirty seconds for a pack, which was settled when they were. What used
     * to follow from that was asking again every five seconds of the thirty.
     */
    @Test
    @DisplayName("nothing is sent to a place that is still to be left alone, and nobody waits it out")
    void aLongLockoutIsNotAskedDuring() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport()
                .reply(429, "", 30_000L)
                .reply(200, "at last");
        Clockwork time = new Clockwork();
        HttpFetcher fetcher = new HttpFetcher(transport, new RateLimiter(100, time, time), 4, 500L, time);

        assertThatThrownBy(() -> fetcher.get("http://x/y", NO_HEADERS, "a card"))
                .isInstanceOf(FetchException.class).hasMessageContaining("429");
        assertThat(transport.requestCount()).isEqualTo(1);
        assertThat(time.now).as("how long that took").isLessThanOrEqualTo(4 * HttpFetcher.LONGEST_WAIT_MILLIS);
        assertThat(time.longest).isLessThanOrEqualTo(HttpFetcher.LONGEST_WAIT_MILLIS);

        // The next one along waits out what is left, and goes the moment it may.
        assertThat(fetcher.get("http://x/z", NO_HEADERS, "another card").body()).isEqualTo("at last");
        assertThat(time.now).isEqualTo(30_000L);
        assertThat(transport.requestCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("a place that wants a little longer than one wait gets it")
    void aWaitPastTheLongestIsMadeOfTwo() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport().reply(429, "", 8_000L).reply(200, "at last");
        Clockwork time = new Clockwork();
        HttpFetcher fetcher = new HttpFetcher(transport, new RateLimiter(100, time, time), 4, 500L, time);

        assertThat(fetcher.get("http://x/y", NO_HEADERS, "a card").body()).isEqualTo("at last");
        assertThat(time.now).isEqualTo(8_000L);
    }

    /** One clock for the limiter and the fetcher, which only moves when somebody sleeps. */
    private static final class Clockwork implements RateLimiter.Clock, RateLimiter.Sleeper {
        private long now;
        private long longest;

        @Override
        public long currentTimeMillis() {
            return now;
        }

        @Override
        public void sleep(long millis) {
            now += millis;
            longest = Math.max(longest, millis);
        }
    }

    /** And our own doubling still wins when it is the longer of the two. */
    @Test
    @DisplayName("a far end that asks for less than we would wait anyway gets our wait")
    void ourOwnWaitIsTheFloor() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport()
                .reply(429, "", 10L)
                .reply(200, "at last");
        Held limiter = new Held();
        List<Long> slept = new ArrayList<>();

        HttpFetcher fetcher = new HttpFetcher(transport, limiter.limiter, 4, 500L, slept::add);
        assertThat(fetcher.get("http://x/y", NO_HEADERS, "a card").body()).isEqualTo("at last");

        assertThat(slept).containsExactly(500L);
    }

    @Test
    @DisplayName("a far end that never recovers is reported, not waited on for ever")
    void aFarEndThatNeverRecoversIsReported() {
        FakeHttpTransport transport = new FakeHttpTransport()
                .reply(429, "").reply(429, "").reply(429, "").reply(429, "");

        HttpFetcher fetcher = new HttpFetcher(
                transport, new Held().limiter, 4, 1L, millis -> { });

        assertThatThrownBy(() -> fetcher.get("http://x/y", NO_HEADERS, "a card"))
                .isInstanceOf(FetchException.class)
                .hasMessageContaining("429");
        assertThat(transport.requestCount()).isEqualTo(4);
    }

    @Test
    @DisplayName("a 5xx is retried without telling the limiter to stand down")
    void aServerFaultIsNotARateProblem() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport()
                .reply(503, "").reply(200, "recovered");
        Held limiter = new Held();

        HttpFetcher fetcher = new HttpFetcher(transport, limiter.limiter, 4, 1L, millis -> { });
        assertThat(fetcher.get("http://x/y", NO_HEADERS, "a card").body())
                .isEqualTo("recovered");

        assertThat(limiter.heldFor)
                .describedAs("a server having a moment is not the mod asking too often")
                .isEmpty();
    }

    /**
     * A real limiter on a stopped clock, which records what it made a caller wait.
     * <p>The real class rather than a stand-in for it, because what is being checked is that
     * a hold-off actually holds the next request off - not that a method was called.
     */
    private static final class Held implements RateLimiter.Clock, RateLimiter.Sleeper {
        private final List<Long> heldFor = new ArrayList<>();
        private final RateLimiter limiter = new RateLimiter(0, this, this);

        @Override
        public long currentTimeMillis() {
            return 0;
        }

        @Override
        public void sleep(long millis) {
            heldFor.add(millis);
        }
    }

    @Test
    @DisplayName("a file that moved on the same host is followed, and one sent to another host is not")
    void redirectsAreFollowedOnTheSameHostOnly() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport();
        transport.replyWith(new HttpTransport.HttpReply(301, "", 0L, "https://mtgjson.com/api/v5/CON_.json"));
        transport.reply(200, "conflux");
        HttpFetcher fetcher = new HttpFetcher(transport, new RateLimiter(0L, System::currentTimeMillis, ignored -> { }), 4, 500L, ignored -> { });

        assertThat(fetcher.get("https://mtgjson.com/api/v5/CON.json", NO_HEADERS, "Conflux").body()).isEqualTo("conflux");
        assertThat(transport.requests().get(1).url()).isEqualTo("https://mtgjson.com/api/v5/CON_.json");

        FakeHttpTransport elsewhere = new FakeHttpTransport();
        elsewhere.replyWith(new HttpTransport.HttpReply(302, "", 0L, "https://evil.example/CON.json"));
        HttpFetcher refusing = new HttpFetcher(elsewhere, new RateLimiter(0L, System::currentTimeMillis, ignored -> { }), 4, 500L, ignored -> { });
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> refusing.get("https://mtgjson.com/api/v5/CON.json", NO_HEADERS, "Conflux"))
                .isInstanceOf(FetchException.class);
        assertThat(elsewhere.requestCount()).isEqualTo(1);
    }
}
