package dev.gathering.client;

import dev.gathering.client.GatheringSprites.Element;
import dev.gathering.core.card.Rarity;
import dev.gathering.item.CardComponent;
import dev.gathering.network.CardSummary;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * What color a card's name is written in, and the mark beside one its reader is looking for.
 * <p>One place, because it is one sentence said on several screens: gold is a rare wherever it is read,
 * and green is a card on your wants list. The list of missing cards had these to itself, so a trade - the
 * one screen where a card changes hands on the strength of its name - wrote a mythic and a basic land in
 * the same gray.
 * <p>Client-only.
 */
final class CardNameColors {

    /** A card's rarity, in the colors the game already prints rarities in. */
    private static final int COMMON = 0xFFB8B8B8;
    private static final int UNCOMMON = 0xFFB9C7D4;
    private static final int RARE = 0xFFD9C07A;
    private static final int MYTHIC = 0xFFD98C4A;

    /**
     * A card on the list is named in the color of the list rather than of its rarity: green, which no
     * rarity is. It was a warm yellow, and the owner could not tell a wanted card from a rare one.
     */
    static final int WANTED = 0xFF7FD67A;

    /** How much room the mark beside a wanted card's name takes. */
    static final int MARK_WIDTH = 5;

    /** How far in from a card's corner its mark is drawn. */
    private static final int MARK_IN = 2;

    private CardNameColors() {
    }

    static int of(Rarity rarity) {
        return switch (rarity) {
            case MYTHIC -> MYTHIC;
            case RARE -> RARE;
            case UNCOMMON -> UNCOMMON;
            default -> COMMON;
        };
    }

    /** Whether this printing is on the reader's wants list. */
    static boolean isWanted(CardComponent card) {
        return card.scryfallId().filter(ClientWants::wants).isPresent();
    }

    /** What to write this card's name in: the list's color if it is on the list, its rarity's if not. */
    static int of(CardComponent card) {
        return isWanted(card) ? WANTED
                : ClientCardCache.get().summary(card).map(CardSummary::rarity).map(CardNameColors::of).orElse(COMMON);
    }

    /** Marks a card somebody is chasing, in the corner of it. */
    static void mark(GuiGraphicsExtractor graphics, CardComponent card, int cardLeft, int cardTop) {
        if (isWanted(card)) {
            GatheringSprites.draw(graphics, Element.WANTED_MARK,
                    cardLeft + MARK_IN, cardTop + MARK_IN, MARK_WIDTH, MARK_WIDTH);
        }
    }
}
