package dev.gathering.core.sealed;

import static org.assertj.core.api.Assertions.assertThat;

import dev.gathering.core.booster.MtgjsonFeed;
import dev.gathering.core.net.HttpFetcher;
import dev.gathering.core.net.HttpTransport;
import dev.gathering.core.net.RateLimiter;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What a set sold, with the cards its decks and promos borrow from other sets.
 * <p>Shaped on Kaldheim Commander: a deck of two new cards and the rest from Kaldheim, which read
 * with its own file alone was fifty-nine cards of a hundred and sold as if it were all of them.
 */
class SetCatalogTest {

    @TempDir
    Path cache;

    private final Map<String, String> files = new HashMap<>();
    private final Set<String> down = new java.util.HashSet<>();
    private final List<String> asked = new ArrayList<>();

    @Test
    @DisplayName("a deck is finished with the cards the set it came out beside printed")
    void aDeckBorrowsFromTheSetsItNames() throws Exception {
        files.put("TSC", set("TSC", cards("new"), precon("Elven Empire"),
                deck("Elven Empire", "\"TSC\", \"TST\"", "new", "old")));
        files.put("TST", set("TST", cards("old"), "", ""));

        SetCatalog read = SetCatalog.read(feed(), "tsc");

        SealedDeck deck = read.lookup().deck("tsc", "Elven Empire");
        assertThat(deck.isWhole()).isTrue();
        assertThat(deck.size()).isEqualTo(2);
        assertThat(shelf(read)).containsExactly("Elven Empire Box");
        assertThat(read.worthRereading()).isFalse();
        assertThat(asked).containsExactly("TSC", "TST");
    }

    @Test
    @DisplayName("a deck short of a card nobody has is not sold, and a box of it already bought still opens")
    void aShortDeckIsNotSold() throws Exception {
        files.put("TSC", set("TSC", cards("new"), precon("Elven Empire"),
                deck("Elven Empire", "\"TSC\", \"TST\"", "new", "nowhere")));
        files.put("TST", set("TST", cards("old"), "", ""));

        SetCatalog read = SetCatalog.read(feed(), "tsc");

        assertThat(shelf(read)).isEmpty();
        assertThat(read.decks().notes()).anySatisfy(note ->
                assertThat(note).contains("Elven Empire is missing 1 card(s)"));
        SealedProduct box = read.products().products().get(0);
        assertThat(SealedContents.opening(box, read.lookup()).decks()).singleElement()
                .satisfies(deck -> assertThat(deck.size()).isEqualTo(1));
    }

    @Test
    @DisplayName("a deck whose other set would not come is neither sold nor torn open, and is worth reading again")
    void aDeckWaitingForAFileStaysShut() throws Exception {
        files.put("TSC", set("TSC", cards("new"), precon("Elven Empire"),
                deck("Elven Empire", "\"TSC\", \"TST\"", "new", "old")));
        files.put("TST", set("TST", cards("old"), "", ""));
        down.add("TST");
        MtgjsonFeed feed = feed();

        SetCatalog read = SetCatalog.read(feed, "tsc");

        assertThat(shelf(read)).isEmpty();
        assertThat(read.worthRereading()).isTrue();
        SealedProduct box = read.products().products().get(0);
        assertThat(SealedContents.opening(box, read.lookup()).isEmpty())
                .as("opened now it would be one card of two").isTrue();

        down.clear();
        assertThat(shelf(SetCatalog.read(feed, "tsc"))).containsExactly("Elven Empire Box");
    }

    @Test
    @DisplayName("nothing is fetched for a deck this set does not sell, nor once nothing is missing")
    void onlyWhatIsWantedIsFetched() throws Exception {
        files.put("TST", set("TST", cards("new"), precon("Sold"),
                deck("Sold", "\"AAA\", \"BBB\", \"CCC\"", "new", "old") + ", "
                        + deck("Lent Out In Arena", "\"DDD\", \"EEE\"", "new", "elsewhere")));
        files.put("AAA", set("AAA", cards("old"), "", ""));

        assertThat(shelf(SetCatalog.read(feed(), "tst"))).containsExactly("Sold Box");
        assertThat(asked).containsExactly("TST", "AAA");
    }

    @Test
    @DisplayName("the set that finishes the most decks is fetched before one that finishes a few")
    void theSetMostDecksNameComesFirst() throws Exception {
        files.put("TST", set("TST", cards("new"), precon("One") + ", " + precon("Two"),
                deck("One", "\"AAA\", \"BBB\"", "new", "old") + ", " + deck("Two", "\"BBB\"", "new", "old")));
        files.put("BBB", set("BBB", cards("old"), "", ""));

        assertThat(shelf(SetCatalog.read(feed(), "tst"))).containsExactly("One Box", "Two Box");
        assertThat(asked).containsExactly("TST", "BBB");
    }

    @Test
    @DisplayName("a promo in a box is found in the set the box says it is from")
    void aLooseCardIsFoundInItsOwnSet() throws Exception {
        files.put("TST", set("TST", cards("new"), """
                {"uuid": "bundle", "name": "Bundle", "setCode": "TST", "category": "bundle",
                 "contents": {"pack": [{"code": "play", "set": "tst"}, {"code": "play", "set": "tst"}],
                              "card": [{"name": "Promo", "set": "ptst", "uuid": "promo"}]}}""", ""));
        files.put("PTST", set("PTST", cards("promo"), "", ""));

        SetCatalog read = SetCatalog.read(feed(), "tst");

        assertThat(shelf(read)).containsExactly("Bundle");
        assertThat(read.products().products().get(0).contents().cards()).hasSize(1);
    }

    @Test
    @DisplayName("a deck naming more sets than there are does not fetch all of them")
    void thereIsAnEndToIt() throws Exception {
        StringBuilder many = new StringBuilder("\"TST\"");
        for (int one = 100; one < 200; one++) {
            many.append(", \"X").append(one).append('"');
            files.put("X" + one, set("X" + one, cards("other"), "", ""));
        }
        files.put("TST", set("TST", cards("new"), precon("Deck"), deck("Deck", many.toString(), "new", "nowhere")));

        SetCatalog read = SetCatalog.read(feed(), "tst");

        assertThat(asked).hasSize(16).doesNotHaveDuplicates();
        assertThat(read.products().notes()).anySatisfy(note -> assertThat(note).startsWith("stopped after 16 sets"));
    }

    @Test
    @DisplayName("a set with no file sold nothing, and says so")
    void aSetWithNoFileIsEmpty() throws Exception {
        SetCatalog read = SetCatalog.read(feed(), "zzz");

        assertThat(read.products().isEmpty()).isTrue();
        assertThat(read.products().notes()).containsExactly("zzz is not a set with a file");
    }

    // ------------------------------------------------------------------- bits

    private static List<String> shelf(SetCatalog read) {
        return SealedShelf.of(read.products(), read.lookup(), 1).items().stream()
                .map(SealedShelf.Item::name).toList();
    }

    private static String set(String code, String cards, String products, String decks) {
        return """
                {"data": {"code": "%s", "cards": [%s], "sealedProduct": [%s], "decks": [%s]}}
                """.formatted(code, cards, products, decks);
    }

    /** Cards by readable names, each with a printing worked out from its name. */
    private static String cards(String... uuids) {
        List<String> written = new ArrayList<>();
        for (String uuid : uuids) {
            written.add("{\"uuid\": \"%s\", \"identifiers\": {\"scryfallId\": \"%s\"}}"
                    .formatted(uuid, UUID.nameUUIDFromBytes(uuid.getBytes(java.nio.charset.StandardCharsets.UTF_8))));
        }
        return String.join(", ", written);
    }

    private static String precon(String deck) {
        return """
                {"uuid": "%s", "name": "%s Box", "setCode": "TST", "category": "deck", "subtype": "commander",
                 "contents": {"deck": [{"name": "%s", "set": "%s"}]}}""".formatted(deck, deck, deck,
                deck.equals("Elven Empire") ? "tsc" : "tst");
    }

    private static String deck(String name, String sources, String... uuids) {
        List<String> written = new ArrayList<>();
        for (String uuid : uuids) {
            written.add("{\"count\": 1, \"uuid\": \"%s\"}".formatted(uuid));
        }
        return "{\"name\": \"%s\", \"sourceSetCodes\": [%s], \"mainBoard\": [%s]}"
                .formatted(name, sources, String.join(", ", written));
    }

    /** A host with {@link #files} on it, that is not answering for the ones in {@link #down}. */
    private MtgjsonFeed feed() throws IOException {
        HttpTransport transport = new HttpTransport() {

            @Override
            public HttpReply get(String url, Map<String, String> headers) throws IOException {
                String code = url.substring(url.lastIndexOf('/') + 1).replace(".json", "");
                asked.add(code);
                if (down.contains(code)) {
                    throw new IOException("no answer for " + code);
                }
                String file = files.get(code);
                return file == null ? new HttpReply(404, "") : new HttpReply(200, file);
            }

            @Override
            public HttpReply post(String url, String body, Map<String, String> headers) {
                throw new AssertionError("nothing here is posted");
            }
        };
        return new MtgjsonFeed(new HttpFetcher(transport,
                new RateLimiter(0, System::currentTimeMillis, millis -> { }), 1, 0, millis -> { }),
                "Gathering/test", MtgjsonFeed.DEFAULT_BASE_URL, cache,
                MtgjsonFeed.DEFAULT_MAX_AGE_MILLIS, System::currentTimeMillis);
    }
}
