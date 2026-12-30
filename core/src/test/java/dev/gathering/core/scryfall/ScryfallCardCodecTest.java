package dev.gathering.core.scryfall;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.gathering.core.card.CardMetadata;
import dev.gathering.core.card.Legality;
import dev.gathering.core.card.Rarity;
import dev.gathering.core.testing.Fixtures;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ScryfallCardCodecTest {

    @Test
    void readsARealPrinting() {
        CardMetadata solRing = Fixtures.card("sol_ring");

        assertThat(solRing.scryfallId()).isEqualTo(UUID.fromString("5805f64c-dd88-4e94-8f0a-a01dae67e3ba"));
        assertThat(solRing.name()).isEqualTo("Sol Ring");
        assertThat(solRing.setCode()).isEqualTo("ltc");
        assertThat(solRing.collectorNumber()).isEqualTo("284");
        assertThat(solRing.rarity()).isEqualTo(Rarity.UNCOMMON);
        assertThat(solRing.typeLine()).contains("Artifact");
        assertThat(solRing.oracleId()).isNotNull();
        assertThat(solRing.legalityIn("commander")).isEqualTo(Legality.LEGAL);
        assertThat(solRing.usdPrice()).isPresent();
    }

    /**
     * A server holds every card it has looked up. Read twice, the same card must share its
     * repeated parts - the legality table and the words in it - rather than hold two of each:
     * those were most of every kilobyte a cached card cost.
     */
    @Test
    @DisplayName("cards read separately share their legality tables and repeated words")
    void repeatedPartsOfCardsAreKeptOnce() {
        CardMetadata one = Fixtures.card("sol_ring");
        CardMetadata two = Fixtures.card("sol_ring");

        assertThat(one).isEqualTo(two);
        assertThat(one.legalities()).isSameAs(two.legalities());
        assertThat(one.setName()).isSameAs(two.setName());
        assertThat(one.typeLine()).isSameAs(two.typeLine());
        assertThat(one.faces().isEmpty() || one.faces().get(0).artist() == two.faces().get(0).artist()).isTrue();
    }

    @Test
    @DisplayName("a transform card's faces each keep their own text and art")
    void readsBothFacesOfATransformCard() {
        CardMetadata delver = Fixtures.card("delver_of_secrets");

        assertThat(delver.layout()).isEqualTo("transform");
        assertThat(delver.faces()).hasSize(2);
        assertThat(delver.faces().get(0).oracleText()).isNotBlank();
        assertThat(delver.faces().get(1).power()).isEqualTo("3");
        assertThat(delver.faces().get(0).imageUris().normal())
                .isNotEqualTo(delver.faces().get(1).imageUris().normal());
    }

    @Test
    @DisplayName("a card with two pictures has the color and the cost of its front face")
    void aTransformCardIsWhatItsFrontFaceIs() {
        // Scryfall puts neither on the card itself, so Delver of Secrets read as colorless and free.
        JsonObject raw = Fixtures.json("delver_of_secrets");
        assertThat(raw.has("colors")).isFalse();
        assertThat(raw.has("mana_cost")).isFalse();

        CardMetadata delver = Fixtures.card("delver_of_secrets");
        assertThat(delver.colors()).containsExactly("U");
        assertThat(delver.manaCost()).isEqualTo("{U}");
        // What the card does say of itself is still its own: both halves of a split card.
        assertThat(Fixtures.card("fire_ice").colors()).containsExactlyInAnyOrder("U", "R");
        assertThat(Fixtures.card("fire_ice").manaCost()).isEqualTo("{1}{R} // {1}{U}");
    }

    @Test
    @DisplayName("a card printed on both sides is the same card as its ordinary printing")
    void aReversiblePrintingSaysWhichCardItIs() {
        CardMetadata reversible = ScryfallCardCodec.parse(JsonParser.parseString("""
                {"id":"00000000-0000-4000-8000-000000000001","name":"Sol Ring // Sol Ring",
                 "layout":"reversible_card","color_identity":[],"set":"sld","collector_number":"1",
                 "card_faces":[
                  {"name":"Sol Ring","oracle_id":"6ad8011d-3471-4369-9d68-b264cc027487","cmc":1.0,
                   "type_line":"Artifact","mana_cost":"{1}","colors":[],"layout":"normal"},
                  {"name":"Sol Ring","oracle_id":"6ad8011d-3471-4369-9d68-b264cc027487","cmc":1.0,
                   "type_line":"Artifact","mana_cost":"{1}","colors":[],"layout":"normal"}]}
                """).getAsJsonObject()).orElseThrow();

        assertThat(reversible.oracleId()).isEqualTo(Fixtures.card("sol_ring").oracleId());
        assertThat(reversible.cmc()).isEqualTo(1.0);
        assertThat(reversible.typeLine()).isEqualTo("Artifact");
        assertThat(reversible.manaCost()).isEqualTo("{1}");
        assertThat(reversible.isLand()).isFalse();
    }

    @Test
    @DisplayName("a split card is two lots of text but only one picture")
    void aSplitCardCarriesItsOneImageOnTheFrontFaceOnly() {
        // Fire // Ice is two halves printed on one piece of card, so Scryfall publishes one
        // image at card level and none per face. Handing that image to both faces makes the
        // card look like two faces that happen to match, and everything that draws per face
        // then draws the same picture twice - which is what it did.
        CardMetadata fireIce = Fixtures.card("fire_ice");

        assertThat(fireIce.layout()).isEqualTo("split");
        assertThat(fireIce.faces()).hasSize(2);
        assertThat(fireIce.faces().get(0).name()).isEqualTo("Fire");
        assertThat(fireIce.faces().get(1).name()).isEqualTo("Ice");

        assertThat(fireIce.faces().get(0).hasImages()).isTrue();
        assertThat(fireIce.faces().get(1).hasImages()).isFalse();
    }

    @Test
    void unknownRaritiesAndLegalitiesDegradeRatherThanThrow() {
        JsonObject json = Fixtures.json("sol_ring");
        json.addProperty("rarity", "supermythic");
        json.getAsJsonObject("legalities").addProperty("commander", "sideways");

        CardMetadata card = ScryfallCardCodec.parse(json).orElseThrow();

        assertThat(card.rarity()).isEqualTo(Rarity.UNKNOWN);
        assertThat(card.legalityIn("commander")).isEqualTo(Legality.UNKNOWN);
    }

    @Test
    @DisplayName("an object that is not a card is a miss, not an exception")
    void nonCardObjectsAreEmpty() {
        assertThat(ScryfallCardCodec.parse(null)).isEmpty();
        assertThat(ScryfallCardCodec.parse(new JsonObject())).isEmpty();

        JsonObject error = JsonParser.parseString(
                "{\"object\":\"error\",\"status\":404,\"details\":\"No card found\"}").getAsJsonObject();
        assertThat(ScryfallCardCodec.parse(error)).isEmpty();
    }

    @Test
    void missingOptionalFieldsBecomeNullsRatherThanCrashes() {
        JsonObject json = Fixtures.json("sol_ring");
        json.remove("oracle_text");
        json.remove("prices");
        json.remove("legalities");
        json.remove("image_uris");
        json.remove("oracle_id");

        CardMetadata card = ScryfallCardCodec.parse(json).orElseThrow();

        assertThat(card.oracleText()).isNull();
        assertThat(card.oracleId()).isNull();
        assertThat(card.prices()).isEmpty();
        assertThat(card.legalities()).isEmpty();
        assertThat(card.images().isEmpty()).isTrue();
        assertThat(card.usdPrice()).isEmpty();
    }

    @Test
    void collectionEnvelopesKeepEachCardsRawJson() {
        JsonObject response = JsonParser
                .parseString(Fixtures.collectionResponse("sol_ring", "delver_of_secrets"))
                .getAsJsonObject();

        var entries = ScryfallCardCodec.parseCollectionEntries(response);

        assertThat(entries).hasSize(2);
        assertThat(entries.get(0).raw().get("id").getAsString())
                .isEqualTo(entries.get(0).metadata().scryfallId().toString());
    }
}
