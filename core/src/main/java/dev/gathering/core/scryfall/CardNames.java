package dev.gathering.core.scryfall;

import dev.gathering.core.card.CardFace;
import dev.gathering.core.card.CardMetadata;
import dev.gathering.core.text.Folded;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * What a card answers to, and how directly.
 * <p>A card with two faces answers to its whole name and to either face, because that is how people
 * write them. It used to answer to all three equally, and the cheapest card answering won. Then
 * Scryfall started listing cards whose second face is a card that already exists - Emeritus of Woe
 * carries Demonic Tutor - and "1 Demonic Tutor" imported a Vampire, for being sixty dollars cheaper
 * than the card that was asked for. So a card named that beats a card with that on its front, which
 * beats a card with it somewhere on the back, and only then does price decide.
 * <p>One place for the rule, because the local index, the cache and the reply from Scryfall all have
 * to agree about it: whichever of the three answered used to decide which card a line meant.
 */
public final class CardNames {

    /** The card's own name, all of it. */
    public static final int WHOLE = 0;

    /** The face it is known by: "Fire" for Fire // Ice, "Delver of Secrets" for the card it turns into. */
    public static final int FRONT = 1;

    /** Any other face. A card may well exist whose own name this is. */
    public static final int OTHER_FACE = 2;

    /** Not one of this card's names at all. */
    public static final int NOT_ITS_NAME = 3;

    /** The one layout whose second face is usually an existing card, name and all. Scryfall's word for it. */
    static final String BORROWS_NAMES = "prepare";

    /** One slash or two, however spaced: exporters write "Fire // Ice", Magic Online "Fire/Ice". */
    private static final Pattern BETWEEN_FACES = Pattern.compile("\\s*//?\\s*");

    /** Slashes with room beside them, which are always between two faces and never part of a name. */
    static final Pattern SPACED_SLASHES = Pattern.compile("\\s//|//\\s");

    private static final String SEPARATOR = " // ";

    private CardNames() {
    }

    /**
     * A name as names are compared: folded, and with whatever stood between two faces written one way.
     * <p>A slash inside a name is written that way too - "SP//dr, Piloted by Peni", "Summon:
     * Choco/Mog" - which is harmless, because both sides of a comparison come through here, and is
     * what makes it unnecessary to guess which slashes separate faces.
     */
    public static String key(String name) {
        return BETWEEN_FACES.matcher(Folded.of(name).strip()).replaceAll(SEPARATOR).strip();
    }

    /** The first of the faces a key names, or the key itself where it names one thing. */
    public static String firstFace(String key) {
        int split = key.indexOf(SEPARATOR);
        return split < 0 ? key : key.substring(0, split);
    }

    /**
     * Every key a card answers to, with how directly.
     * <p>A printing with the same card on both sides is that card. Scryfall names one "Sol Ring // Sol
     * Ring", and nobody looking for Sol Ring means anything else by it.
     */
    public static Map<String, Integer> of(String name, List<String> faces) {
        Map<String, Integer> keys = new LinkedHashMap<>();
        add(keys, name, WHOLE);
        boolean sameOnEverySide = faces.stream().map(CardNames::key).distinct().count() == 1;
        for (int face = 0; face < faces.size(); face++) {
            add(keys, faces.get(face), sameOnEverySide ? WHOLE : face == 0 ? FRONT : OTHER_FACE);
        }
        return keys;
    }

    static Map<String, Integer> of(CardMetadata card) {
        return of(card.name(), card.faces().stream().map(CardFace::name).toList());
    }

    /** How directly this card answers to what somebody wrote, lowest first. */
    static int closeness(String asked, CardMetadata card) {
        Map<String, Integer> names = of(card);
        String key = key(asked);
        Integer direct = names.get(key);
        if (direct != null) {
            return direct;
        }
        // Both halves are this card's and the whole is not, which is an ordinary printing asked for
        // by the name of a double-sided one.
        return List.of(key.split(SEPARATOR)).stream().allMatch(names::containsKey) ? FRONT : NOT_ITS_NAME;
    }

    private static void add(Map<String, Integer> keys, String name, int closeness) {
        String key = key(name);
        if (!key.isEmpty()) {
            keys.putIfAbsent(key, closeness);
        }
    }
}
