package dev.gathering.core.decklist;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A deck written out as the text every deck site and {@link DecklistParser} read back.
 * <p>The way in was half a door: a list could be pasted into the mod and nothing built here could be taken
 * out of it, to be shown to somebody, checked on a site, or imported on another server.
 * <p>Names and counts, with the sections under the headings Arena writes. The commander is first, where
 * every site looks for one, and a section with nothing in it is not mentioned.
 */
public final class DecklistWriter {

    private DecklistWriter() {
    }

    /** @param names one name per copy, so four of a card is the name four times */
    public static String write(List<String> commanders, List<String> deck, List<String> sideboard) {
        StringBuilder text = new StringBuilder();
        section(text, "Commander", commanders);
        section(text, "Deck", deck);
        section(text, "Sideboard", sideboard);
        return text.toString();
    }

    private static void section(StringBuilder text, String heading, List<String> names) {
        if (names.isEmpty()) {
            return;
        }
        Map<String, Integer> counted = new LinkedHashMap<>();
        for (String name : names) {
            counted.merge(name, 1, Integer::sum);
        }
        if (!text.isEmpty()) {
            text.append('\n');
        }
        text.append(heading).append('\n');
        counted.forEach((name, count) -> text.append(count).append(' ').append(name).append('\n'));
    }
}
