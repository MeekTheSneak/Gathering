package dev.gathering.core.text;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Text as it is compared rather than as it is shown: lower case, with the accents off.
 * <p>Nobody types "Lim-Dûl" or "Nazgûl" on a keyboard that has no û, and half the lists people
 * paste have already lost it. Scryfall answers the plain spelling, so a comparison here that did
 * not was a card found and then thrown away as somebody else's. Both sides of every comparison go
 * through this, so a name written with its accents still finds itself.
 */
public final class Folded {

    private Folded() {
    }

    public static String of(String text) {
        if (text == null) {
            return "";
        }
        String lower = text.toLowerCase(Locale.ROOT);
        // Nearly every name is plain, and a search asks this of every card in a collection.
        if (lower.chars().allMatch(letter -> letter < 0x80)) {
            return lower;
        }
        StringBuilder plain = new StringBuilder(lower.length());
        Normalizer.normalize(lower, Normalizer.Form.NFD).chars()
                .filter(letter -> Character.getType(letter) != Character.NON_SPACING_MARK)
                .forEach(letter -> plain.append((char) letter));
        return plain.toString();
    }
}
