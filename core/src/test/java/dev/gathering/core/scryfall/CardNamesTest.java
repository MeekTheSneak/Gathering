package dev.gathering.core.scryfall;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.gathering.core.card.CardMetadata;
import dev.gathering.core.net.FakeHttpTransport;
import dev.gathering.core.net.RateLimiter;
import dev.gathering.core.testing.Fixtures;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Which card a name means, when more than one card has it written on it somewhere.
 * <p>The first of these was a real import: "1 Demonic Tutor" came in as Emeritus of Woe, a Vampire
 * with Demonic Tutor for a second face and a sixth of the price.
 */
class CardNamesTest {

    private static final JsonObject TUTOR = Fixtures.printing("Demonic Tutor", "cmm", "150", "70.92");
    private static final JsonObject EMERITUS = Fixtures.printing("Emeritus of Woe // Demonic Tutor", "sos", "80",
            "11.44", "Emeritus of Woe", "Demonic Tutor");

    static {
        EMERITUS.addProperty("layout", "prepare");
    }

    private static final JsonObject FIRE_ICE =
            Fixtures.printing("Fire // Ice", "dmr", "215", "0.23", "Fire", "Ice");
    private static final JsonObject PENI = Fixtures.printing("SP//dr, Piloted by Peni", "spm", "147", "1.00");
    private static final JsonObject EOWYN = Fixtures.printing("Éowyn, Fearless Knight", "ltr", "201", "0.40");

    @Test
    @DisplayName("a card's own name comes before the same words on another card's second face")
    void theCardComesBeforeTheFace() {
        assertThat(CardNames.closeness("demonic tutor", card(TUTOR))).isEqualTo(CardNames.WHOLE);
        assertThat(CardNames.closeness("Emeritus of Woe", card(EMERITUS))).isEqualTo(CardNames.FRONT);
        assertThat(CardNames.closeness("Demonic Tutor", card(EMERITUS))).isEqualTo(CardNames.OTHER_FACE);
        assertThat(CardNames.closeness("Vampiric Tutor", card(EMERITUS))).isEqualTo(CardNames.NOT_ITS_NAME);
    }

    @Test
    @DisplayName("a printing with the same card on both sides is that card, whichever way it is written")
    void aReversiblePrintingIsTheCard() {
        CardMetadata reversible = card(Fixtures.printing("Sol Ring // Sol Ring", "sld", "1512", "30.00",
                "Sol Ring", "Sol Ring"));
        assertThat(CardNames.closeness("Sol Ring", reversible)).isEqualTo(CardNames.WHOLE);
        CardMetadata ordinary = card(Fixtures.printing("Sol Ring", "c21", "263", "1.50"));
        assertThat(CardNames.closeness("Sol Ring // Sol Ring", ordinary)).isEqualTo(CardNames.FRONT);
        // Half right is not right: the first half is a card, and this is not it.
        assertThat(CardNames.closeness("Sol Ring // Mana Crypt", ordinary)).isEqualTo(CardNames.NOT_ITS_NAME);
    }

    @Test
    @DisplayName("slashes, spacing, case and accents do not make a different card")
    void spellingsOfOneName() {
        for (String written : List.of("Fire // Ice", "Fire//Ice", "Fire/Ice", "fire / ice")) {
            assertThat(CardNames.closeness(written, card(FIRE_ICE))).as(written).isEqualTo(CardNames.WHOLE);
        }
        assertThat(CardNames.closeness("Eowyn, Fearless Knight", card(EOWYN))).isEqualTo(CardNames.WHOLE);
        assertThat(CardNames.closeness("Éowyn, Fearless Knight", card(EOWYN))).isEqualTo(CardNames.WHOLE);
        assertThat(CardNames.closeness("SP//dr, Piloted by Peni", card(PENI))).isEqualTo(CardNames.WHOLE);
        assertThat(CardNames.closeness("SP", card(PENI))).isEqualTo(CardNames.NOT_ITS_NAME);
    }

    @Test
    @DisplayName("with both in one reply, each line gets the card it named")
    void eachLineGetsItsOwnCard() throws Exception {
        // Emeritus first in the reply, which is what handed it to both lines.
        FakeHttpTransport transport = new FakeHttpTransport().reply(200, Fixtures.collectionOf(EMERITUS, TUTOR));
        CardQuery tutor = CardQuery.byName("Demonic Tutor");
        CardQuery emeritus = CardQuery.byName("Emeritus of Woe // Demonic Tutor");

        CollectionResult result = client(transport).resolve(List.of(emeritus, tutor));

        assertThat(result.get(tutor)).map(CardMetadata::name).contains("Demonic Tutor");
        assertThat(result.get(emeritus)).map(CardMetadata::name).contains("Emeritus of Woe // Demonic Tutor");
    }

    @Test
    @DisplayName("the printing chooser lists printings of the card, not cards with it on the back")
    void theChooserListsOnlyTheCard() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport().reply(200, Fixtures.collectionOf(EMERITUS, TUTOR));

        assertThat(client(transport).printingsOf("Demonic Tutor")).extracting(CardMetadata::name)
                .containsExactly("Demonic Tutor");
    }

    @Test
    @DisplayName("the cache does not answer with a second face, because it cannot know there is no such card")
    void theCacheSaysItDoesNotKnow() {
        InMemoryCardMetadataStore store = new InMemoryCardMetadataStore();
        store.store(card(EMERITUS), null);
        assertThat(store.find(CardQuery.byName("Demonic Tutor"))).isEmpty();
        assertThat(store.find(CardQuery.byNameInSet("Demonic Tutor", "sos"))).isEmpty();
        assertThat(store.find(CardQuery.byName("Emeritus of Woe"))).isPresent();

        store.store(card(TUTOR), null);
        assertThat(store.find(CardQuery.byName("Demonic Tutor"))).map(CardMetadata::setCode).contains("cmm");
        // Every other second face is that card and no other, so it still answers with no network.
        store.store(card(FIRE_ICE), null);
        assertThat(store.find(CardQuery.byName("Fire/Ice"))).isPresent();
        assertThat(store.find(CardQuery.byName("Ice"))).isPresent();
        store.store(card(EOWYN), null);
        assertThat(store.find(CardQuery.byName("eowyn, fearless knight"))).isPresent();
    }

    @Test
    @DisplayName("a card with slashes in its name is asked for by all of it")
    void aNameWithSlashesInItGoesWhole() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport().reply(200, Fixtures.collectionOf(PENI));
        CardQuery peni = CardQuery.byName("SP//dr, Piloted by Peni");

        assertThat(client(transport).resolve(List.of(peni)).get(peni)).isPresent();
        assertThat(askedFor(transport, 0)).isEqualTo("SP//dr, Piloted by Peni");
        assertThat(transport.requestCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("a split card written as Magic Online writes it is asked for again by its first half")
    void aSplitCardWithNothingRoundItsSlash() throws Exception {
        for (String written : List.of("Fire/Ice", "Fire//Ice")) {
            FakeHttpTransport transport = new FakeHttpTransport()
                    .reply(200, Fixtures.collectionResponse("sol_ring"))
                    .reply(200, Fixtures.collectionOf(FIRE_ICE));
            CardQuery split = CardQuery.byName(written);
            CardQuery ring = CardQuery.byName("Sol Ring");
            CardQuery nobody = CardQuery.byName("Not A Real Card");

            CollectionResult result = client(transport).resolve(List.of(split, ring, nobody));

            assertThat(askedFor(transport, 1)).isEqualTo("Fire");
            assertThat(result.get(split)).as(written).map(CardMetadata::name).contains("Fire // Ice");
            assertThat(result.get(ring)).isPresent();
            assertThat(result.notFound()).containsExactly(nobody);
        }
    }

    @Test
    @DisplayName("a name typed without its accents keeps the card Scryfall found for it")
    void anUnaccentedNameKeepsItsCard() throws Exception {
        FakeHttpTransport transport = new FakeHttpTransport().reply(200, Fixtures.collectionOf(EOWYN));
        CardQuery eowyn = CardQuery.byName("Eowyn, Fearless Knight");

        assertThat(client(transport).resolve(List.of(eowyn)).get(eowyn)).isPresent();
    }

    private static CardMetadata card(JsonObject json) {
        return ScryfallCardCodec.parse(json).orElseThrow();
    }

    private static String askedFor(FakeHttpTransport transport, int request) {
        return JsonParser.parseString(transport.requests().get(request).body()).getAsJsonObject()
                .getAsJsonArray("identifiers").get(0).getAsJsonObject().get("name").getAsString();
    }

    private static ScryfallClient client(FakeHttpTransport transport) {
        return new ScryfallClient(transport, new RateLimiter(0, () -> 0L, millis -> { }), "Gathering test",
                "https://api.example.invalid", 3, millis -> { });
    }
}
