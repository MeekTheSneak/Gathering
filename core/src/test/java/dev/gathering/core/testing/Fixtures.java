package dev.gathering.core.testing;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.gathering.core.card.CardMetadata;
import dev.gathering.core.scryfall.ScryfallCardCodec;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Real Scryfall responses, saved verbatim.
 * <p>Hand-written fixtures test the parser we imagined; these test the one Scryfall
 * actually talks to, including the fields nobody remembers exist.
 */
public final class Fixtures {

    private Fixtures() {
    }

    public static JsonObject json(String name) {
        String path = "/scryfall/" + name + ".json";
        try (InputStream in = Fixtures.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalArgumentException("Missing fixture " + path);
            }
            return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static CardMetadata card(String name) {
        return ScryfallCardCodec.parse(json(name)).orElseThrow();
    }

    /**
     * A printing cut down to what names and prices it, for questions about which card a name means.
     * <p>Faces where it has them, named as Scryfall names them; the whole name is the caller's.
     */
    public static JsonObject printing(String name, String setCode, String number, String usd, String... faces) {
        JsonObject card = new JsonObject();
        card.addProperty("id", java.util.UUID.nameUUIDFromBytes(
                (name + setCode + number).getBytes(StandardCharsets.UTF_8)).toString());
        card.addProperty("name", name);
        card.addProperty("set", setCode);
        card.addProperty("set_type", "expansion");
        card.addProperty("collector_number", number);
        card.addProperty("lang", "en");
        JsonObject prices = new JsonObject();
        prices.addProperty("usd", usd);
        card.add("prices", prices);
        if (faces.length > 0) {
            com.google.gson.JsonArray cardFaces = new com.google.gson.JsonArray();
            for (String face : faces) {
                JsonObject one = new JsonObject();
                one.addProperty("name", face);
                cardFaces.add(one);
            }
            card.add("card_faces", cardFaces);
        }
        return card;
    }

    /** Wraps fixtures in the envelope the collection endpoint returns. */
    public static String collectionResponse(String... fixtureNames) {
        return collectionOf(java.util.Arrays.stream(fixtureNames).map(Fixtures::json).toArray(JsonObject[]::new));
    }

    /** The same envelope round cards made for one test. */
    public static String collectionOf(JsonObject... cards) {
        JsonObject response = new JsonObject();
        com.google.gson.JsonArray data = new com.google.gson.JsonArray();
        for (JsonObject card : cards) {
            data.add(card);
        }
        response.addProperty("object", "list");
        response.add("data", data);
        response.add("not_found", new com.google.gson.JsonArray());
        return response.toString();
    }
}
