package dev.gathering.core.scryfall;

import dev.gathering.core.card.CardMetadata;
import java.util.Locale;

/**
 * Ties a card Scryfall returned back to the query that asked for it.
 * <p>Its own class rather than a private helper because positional matching is the obvious
 * wrong answer here and it is wrong quietly: Scryfall returns found cards in request order
 * but drops the ones it could not find, so the moment one card is missing every card after
 * it lines up against the wrong decklist line.
 */
public final class CardQueryMatcher {

    private CardQueryMatcher() {
    }

    public static boolean matches(CardQuery query, CardMetadata card) {
        return closeness(query, card) < CardNames.NOT_ITS_NAME;
    }

    /**
     * How well this card answers this query, lowest first; {@link CardNames#NOT_ITS_NAME} is not at all.
     * <p>Scryfall accepts either half of a double-faced card's name and answers with the whole card, so
     * more than one card in a reply can answer to the same name - and the first of them is not
     * necessarily the one that was meant. A list with both Demonic Tutor and Emeritus of Woe // Demonic
     * Tutor in it has two cards answering "Demonic Tutor", and only one of them is Demonic Tutor.
     */
    static int closeness(CardQuery query, CardMetadata card) {
        if (query == null || card == null) {
            return CardNames.NOT_ITS_NAME;
        }
        return switch (query) {
            case CardQuery.ById byId -> exactlyIf(byId.id().equals(card.scryfallId()));
            case CardQuery.ByName byName -> CardNames.closeness(byName.name(), card);
            case CardQuery.ByNameInSet byNameInSet -> equalsIgnoreCase(byNameInSet.setCode(), card.setCode())
                    ? CardNames.closeness(byNameInSet.name(), card) : CardNames.NOT_ITS_NAME;
            case CardQuery.ByPrinting byPrinting ->
                    exactlyIf(equalsIgnoreCase(byPrinting.setCode(), card.setCode())
                            && equalsIgnoreCase(byPrinting.collectorNumber(), card.collectorNumber()));
        };
    }

    private static int exactlyIf(boolean itIs) {
        return itIs ? CardNames.WHOLE : CardNames.NOT_ITS_NAME;
    }

    private static boolean equalsIgnoreCase(String a, String b) {
        return a != null && b != null && a.toLowerCase(Locale.ROOT).equals(b.toLowerCase(Locale.ROOT));
    }
}
