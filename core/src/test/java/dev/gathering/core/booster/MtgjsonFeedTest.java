package dev.gathering.core.booster;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.gathering.core.net.FakeHttpTransport;
import dev.gathering.core.net.FetchException;
import dev.gathering.core.net.HttpFetcher;
import dev.gathering.core.net.HttpTransport;
import dev.gathering.core.net.RateLimiter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Fetching set files, caching them, and following where a pack reaches. */
class MtgjsonFeedTest {

    private static final String ONE = "11111111-1111-4111-8111-111111111111";
    private static final String TWO = "22222222-2222-4222-8222-222222222222";

    @TempDir
    Path cache;

    // Real time plus however far this test wants to have traveled. A frozen "now" would be
    // earlier than the timestamp the file system puts on a file written a moment later, and
    // every cached file would look like it came from the future.
    private long traveled = 0;

    @Test
    @DisplayName("a set is fetched once and read from the cache after that")
    void aSetIsFetchedOnceAndCached() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport().reply(200, setFile("TST", "a", ONE));
        MtgjsonFeed feed = feed(transport);

        assertThat(feed.collationFor("tst").packs()).containsOnlyKeys("draft");
        assertThat(feed.collationFor("tst").packs()).containsOnlyKeys("draft");

        assertThat(transport.requestCount()).isEqualTo(1);
        assertThat(cache.resolve("TST.json")).exists();
    }

    @Test
    @DisplayName("the URL is the set code and nothing else the caller wrote")
    void theUrlIsBuiltFromTheSetCode() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport().reply(200, setFile("TST", "a", ONE));
        feed(transport).collationFor("TsT");

        assertThat(transport.requests()).singleElement().satisfies(request -> {
            assertThat(request.url()).isEqualTo("https://mtgjson.com/api/v5/TST.json");
            assertThat(request.headers()).containsKey("User-Agent");
        });
    }

    @Test
    @DisplayName("anything that is not a set code never reaches the network or the disk")
    void anythingOtherThanASetCodeIsRefused() {
        FakeHttpTransport transport = new FakeHttpTransport();
        for (String notASetCode : new String[] {
                "../../etc/passwd", "TST/../X", "tst.json", "", "  ", "toolongaset",
                "T ST", "https://elsewhere.example/x"}) {
            assertThatThrownBy(() -> feed(transport).collationFor(notASetCode))
                    .as(notASetCode)
                    .isInstanceOf(FetchException.class)
                    .hasMessageContaining("is not a set code");
        }
        assertThat(transport.requestCount()).isZero();
    }

    @Test
    @DisplayName("a set nobody has a file for is an answer, not a failure")
    void aMissingSetIsAnAnswer() throws Exception {
        MtgjsonFeed feed = feed(new FakeHttpTransport().reply(404, "not found"));

        MtgjsonCollation.Reading reading = feed.collationFor("zzz");
        assertThat(reading.isEmpty()).isTrue();
        assertThat(reading.notes()).containsExactly("ZZZ is not a set MTGJSON has a file for");
    }

    @Test
    @DisplayName("a pack that reaches into another set fetches it and comes out whole")
    void aPackThatReachesElsewhereFetchesIt() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport()
                .reply(200, reachingSetFile())
                .reply(200, setFile("SPG", "guest", TWO));
        MtgjsonFeed feed = feed(transport);

        MtgjsonCollation.Reading reading = feed.collationFor("tst");

        assertThat(transport.requestCount()).isEqualTo(2);
        assertThat(reading.notes()).isEmpty();
        assertThat(reading.alsoNeeds()).isEmpty();
        assertThat(reading.packs()).containsOnlyKeys("play");
        assertThat(reading.pack("play").sheets().get("guest").weights()).hasSize(1);
    }

    @Test
    @DisplayName("a companion set that will not come is a note, not a failure")
    void aCompanionThatWillNotComeIsANote() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport()
                .reply(200, reachingSetFile())
                .failWith(new IOException("the network went away"));

        MtgjsonCollation.Reading reading = feed(transport, 1).collationFor("tst");

        assertThat(reading.packs()).isEmpty();
        assertThat(reading.notes()).anySatisfy(note ->
                assertThat(note).contains("SPG could not be fetched"));
    }

    @Test
    @DisplayName("a promo pack reaching into every set there is does not cost the set its ordinary booster")
    void theOrdinaryPackIsFetchedForFirst() throws Exception {
        // Twelve sets from Zendikar Rising to Wilds of Eldraine opened without their set boosters: "promo"
        // comes before "set" in the file, its prerelease sets used up every companion there was room for,
        // and The List was never asked for.
        StringBuilder many = new StringBuilder();
        Map<String, String> files = new HashMap<>();
        for (int one = 100; one < 160; one++) {
            many.append(many.isEmpty() ? "" : ", ").append("\"P").append(one).append('"');
            files.put("P" + one, setFile("P" + one, "other", ONE));
        }
        files.put("PLST", setFile("PLST", "guest", TWO));
        files.put("TST", """
                {"data": {
                  "code": "TST",
                  "cards": [{"uuid": "a", "identifiers": {"scryfallId": "%s"}}],
                  "booster": {
                    "promo": %s,
                    "set": %s
                  }
                }}
                """.formatted(ONE, reachingKind(many.toString(), "promo-card"), reachingKind("\"PLST\"", "guest")));
        List<String> asked = new ArrayList<>();

        MtgjsonCollation.Reading reading = feed(answering(asked, files)).collationFor("tst");

        assertThat(asked).startsWith("TST", "PLST").doesNotHaveDuplicates();
        assertThat(asked).as("and there is still an end to it").hasSizeLessThan(40);
        assertThat(reading.pack("set").sheets().get("guest").weights()).hasSize(1);
        assertThat(reading.notes()).filteredOn(note -> note.startsWith("stopped after")).hasSize(1);
    }

    @Test
    @DisplayName("a reading short of a companion that would not come says it is worth reading again")
    void aCompanionThatWouldNotComeIsWorthAskingForAgain() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport()
                .reply(200, reachingSetFile())
                .failWith(new IOException("the network went away"))
                .reply(200, setFile("SPG", "guest", TWO));
        MtgjsonFeed feed = feed(transport, 1);

        assertThat(feed.collationFor("tst").worthRereading()).isTrue();

        MtgjsonCollation.Reading again = feed.collationFor("tst");
        assertThat(again.packs()).containsOnlyKeys("play");
        assertThat(again.worthRereading()).isFalse();
    }

    @Test
    @DisplayName("a companion set MTGJSON has no file for will not have one in a minute either")
    void aCompanionThatDoesNotExistIsNotAskedForAgain() throws Exception {
        MtgjsonCollation.Reading reading = feed(new FakeHttpTransport()
                .reply(200, reachingSetFile())
                .reply(404, "not found")).collationFor("tst");

        assertThat(reading.notes()).contains("SPG is not a set MTGJSON has a file for");
        assertThat(reading.worthRereading()).isFalse();
    }

    @Test
    @DisplayName("with MTGJSON not answering, the companions left are read from the disk and not waited for")
    void anOutageIsNotWaitedOutOnceForEverySet() throws Exception {
        List<String> asked = new ArrayList<>();
        String reaching = """
                {"data": {
                  "code": "TST",
                  "cards": [{"uuid": "a", "identifiers": {"scryfallId": "%s"}}],
                  "booster": {"play": %s}
                }}
                """.formatted(ONE, reachingKind("\"AAA\", \"BBB\", \"CCC\", \"KEP\", \"DDD\"", "guest"));
        feed(answering(new ArrayList<>(), Map.of("KEP", setFile("KEP", "guest", TWO)))).setFile("kep");

        MtgjsonCollation.Reading reading =
                feed(answering(asked, Map.of("TST", reaching)), 1).collationFor("tst");

        assertThat(asked).as("nor asked again because a file on the disk was there").containsExactly("TST", "AAA", "BBB");
        assertThat(reading.packs()).as("what is on the disk is still used").containsOnlyKeys("play");
        assertThat(reading.worthRereading()).isTrue();
    }

    @Test
    @DisplayName("a stale cached file is fetched again")
    void aStaleFileIsFetchedAgain() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport()
                .reply(200, setFile("TST", "a", ONE))
                .reply(200, setFile("TST", "a", ONE));
        MtgjsonFeed feed = feed(transport);

        feed.collationFor("tst");
        traveled += MtgjsonFeed.DEFAULT_MAX_AGE_MILLIS + 1;
        feed.collationFor("tst");

        assertThat(transport.requestCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("a stale cached file is used when the fetch fails, and asked for again next time")
    void aStaleFileIsBetterThanNone() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport()
                .reply(200, setFile("TST", "a", ONE))
                .failWith(new IOException("the network went away"))
                .reply(200, setFile("TST", "b", ONE));
        MtgjsonFeed feed = feed(transport, 1);

        feed.collationFor("tst");
        traveled += MtgjsonFeed.DEFAULT_MAX_AGE_MILLIS + 1;

        assertThat(feed.collationFor("tst").packs()).containsOnlyKeys("draft");
        assertThat(feed.collationFor("tst").packs()).containsOnlyKeys("draft");
        assertThat(transport.requestCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("a set that came out months ago is trusted for months, not fetched again every week")
    void aSettledSetIsTrustedLonger() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport()
                .reply(200, setFile("TST", "a", ONE).replace("\"code\": \"TST\",", "\"code\": \"TST\", \"releaseDate\": \"2020-01-01\","))
                .reply(200, setFile("TST", "a", ONE));
        MtgjsonFeed feed = feed(transport);

        feed.collationFor("tst");
        traveled += MtgjsonFeed.DEFAULT_MAX_AGE_MILLIS + 1;
        feed(transport).collationFor("tst");
        assertThat(transport.requestCount()).isEqualTo(1);

        traveled += MtgjsonFeed.SETTLED_MAX_AGE_MILLIS;
        feed(transport).collationFor("tst");
        assertThat(transport.requestCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("a cached file that got corrupted is fetched again rather than failing")
    void aCorruptedCacheIsFetchedAgain() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport()
                .reply(200, setFile("TST", "a", ONE));
        Files.writeString(cache.resolve("TST.json"), "{ this is not", StandardCharsets.UTF_8);

        assertThat(feed(transport).collationFor("tst").packs()).containsOnlyKeys("draft");
        assertThat(transport.requestCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("a set file that is not JSON says so and leaves nothing cached")
    void aReplyThatIsNotJsonIsRefused() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport().reply(200, "<html>nope</html>");

        assertThatThrownBy(() -> feed(transport).collationFor("tst"))
                .isInstanceOf(FetchException.class)
                .hasMessageContaining("not JSON");
        // Nothing at all, not just no set file: a half-written temporary left behind is a
        // cache directory that grows every time somebody's proxy returns a login page.
        try (java.util.stream.Stream<Path> left = Files.list(cache)) {
            assertThat(left).isEmpty();
        }
    }

    // ------------------------------------------------------------------- bits

    private MtgjsonFeed feed(HttpTransport transport) throws IOException {
        return feed(transport, 1);
    }

    private MtgjsonFeed feed(HttpTransport transport, int attempts) throws IOException {
        HttpFetcher fetcher = new HttpFetcher(
                transport, new RateLimiter(0, this::clock, millis -> { }), attempts, 0,
                millis -> { });
        return new MtgjsonFeed(fetcher, "Gathering/test", MtgjsonFeed.DEFAULT_BASE_URL, cache,
                MtgjsonFeed.DEFAULT_MAX_AGE_MILLIS, this::clock);
    }

    /** A host with these files on it, that does not answer for any other. */
    private static HttpTransport answering(List<String> asked, Map<String, String> files) {
        return new HttpTransport() {

            @Override
            public HttpReply get(String url, Map<String, String> headers) throws IOException {
                String code = url.substring(url.lastIndexOf('/') + 1).replace(".json", "");
                asked.add(code);
                if (!files.containsKey(code)) {
                    throw new IOException("no answer for " + code);
                }
                return new HttpReply(200, files.get(code));
            }

            @Override
            public HttpReply post(String url, String body, Map<String, String> headers) {
                throw new AssertionError("nothing here is posted");
            }
        };
    }

    private long clock() {
        return System.currentTimeMillis() + traveled;
    }

    private static String setFile(String code, String uuid, String printing) {
        return """
                {"data": {
                  "code": "%s",
                  "cards": [{"uuid": "%s", "identifiers": {"scryfallId": "%s"}}],
                  "booster": {"draft": {
                    "sourceSetCodes": ["%s"],
                    "sheets": {"common": {"foil": false, "totalWeight": 1, "cards": {"%s": 1}}},
                    "boosters": [{"contents": {"common": 1}, "weight": 1}],
                    "boostersTotalWeight": 1
                  }}
                }}
                """.formatted(code, uuid, printing, code, uuid);
    }

    /** A kind of pack with one slot of its own set's and one out of the sets named. */
    private static String reachingKind(String sources, String guest) {
        return """
                {"sourceSetCodes": [%s],
                 "sheets": {
                   "common": {"foil": false, "totalWeight": 1, "cards": {"a": 1}},
                   "guest":  {"foil": false, "totalWeight": 1, "cards": {"%s": 1}}
                 },
                 "boosters": [{"contents": {"common": 1, "guest": 1}, "weight": 1}],
                 "boostersTotalWeight": 1}
                """.formatted(sources, guest);
    }

    /** A play booster with a slot printed in another set, which is what a real one has. */
    private static String reachingSetFile() {
        return """
                {"data": {
                  "code": "TST",
                  "cards": [{"uuid": "a", "identifiers": {"scryfallId": "%s"}}],
                  "booster": {"play": {
                    "sourceSetCodes": ["TST", "SPG"],
                    "sheets": {
                      "common": {"foil": false, "totalWeight": 1, "cards": {"a": 1}},
                      "guest":  {"foil": false, "totalWeight": 1, "cards": {"guest": 1}}
                    },
                    "boosters": [{"contents": {"common": 1, "guest": 1}, "weight": 1}],
                    "boostersTotalWeight": 1
                  }}
                }}
                """.formatted(ONE);
    }
}
