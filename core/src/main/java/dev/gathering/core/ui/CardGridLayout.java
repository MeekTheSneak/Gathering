package dev.gathering.core.ui;

/**
 * A grid of cards that scrolls inside a box.
 * <p>Drawing and clicking both ask this where a card is, so they cannot disagree about it once the grid has
 * moved: a grid drawn to one rule and hit-tested against another takes the card next to the one pointed at.
 * <p>Scrolling is in pixels, from nothing to {@link #deepest()}, and a card is named by its place in the whole
 * list rather than by its place on the screen.
 * <p>Coordinates are GUI-scaled screen units, origin top left. Pure.
 *
 * @param box       what the cards are cut off at
 * @param scrollbar the bar's track, or {@link Rect#NONE} when every card fits
 * @param rowsWhole how many whole rows the box shows at once, which is what one page is
 */
public record CardGridLayout(
        Rect box, Rect scrollbar, int cards, int cardWidth, int cardHeight, int columns, int rowsWhole,
        int gap, int left, int top, int room) {

    /** How far past its own cell a card is drawn, on each side: the copies behind it, and a ring round it. */
    public record Reach(int above, int right, int left, int below) {

        public static final Reach NONE = new Reach(0, 0, 0, 0);
    }

    /**
     * @param wanted the width a card is given where there is room for it
     * @param least  the narrowest a card may be made to fit a second row in
     * @param cards  how many cards the whole list has
     */
    public static CardGridLayout of(Rect box, Reach reach, int wanted, int least, int gap, int cards) {
        CardGridLayout whole = fitted(box, reach, wanted, least, gap, Math.max(0, cards), 0);
        // The bar takes a column of its own, and only where there is something for it to say. Taking it can
        // only leave fewer cards to a row, so a list too long without the bar is still too long with it.
        return whole.scrolls()
                ? fitted(box, reach, wanted, least, gap, cards,
                        ListScreenLayout.SCROLLBAR + ListScreenLayout.SCROLLBAR_GAP)
                : whole;
    }

    private static CardGridLayout fitted(
            Rect box, Reach reach, int wanted, int least, int gap, int cards, int bar) {
        // The room the cards get, not the room the box has: what a stack leans into and what a ring reaches
        // into come off first, so a card at rest is drawn in full without any of it landing outside.
        int across = Math.max(Math.min(least, Math.max(1, box.width())),
                box.width() - reach.left() - reach.right() - bar);
        int down = Math.max(1, box.height() - reach.above() - reach.below());

        int cardWidth = Math.max(1, Math.min(wanted, across));
        int cardHeight = Math.max(1, CardShape.heightFor(cardWidth));
        // Never taller than the whole box, whatever the width says.
        if (cardHeight > down) {
            cardHeight = down;
            cardWidth = Math.max(1, CardShape.widthFor(cardHeight));
        }
        // And small enough for two rows wherever a card that size is still a card. Height drives the width
        // here, because the room up and down is what is short.
        int forTwoRows = (down - gap) / 2;
        if (cardHeight > forTwoRows && CardShape.heightFor(least) <= forTwoRows) {
            cardHeight = forTwoRows;
            cardWidth = CardShape.widthFor(cardHeight);
        }

        int columns = Math.max(1, (across + gap) / (cardWidth + gap));
        int rowsWhole = Math.max(1, (down + gap) / (cardHeight + gap));
        // Centered in what is left over, rather than against one edge with a wide gutter down the other.
        int used = columns * cardWidth + gap * (columns - 1);
        Rect track = bar == 0 ? Rect.NONE
                : new Rect(box.right() - ListScreenLayout.SCROLLBAR, box.y(), ListScreenLayout.SCROLLBAR,
                        box.height());
        return new CardGridLayout(box, track, cards, cardWidth, cardHeight, columns, rowsWhole, gap,
                box.x() + reach.left() + (across - used) / 2, box.y() + reach.above(), down);
    }

    /** How far apart the tops of two rows are, which is how far one turn of the wheel goes. */
    public int rowPitch() {
        return cardHeight + gap;
    }

    /** How many rows the whole list is. */
    public int rows() {
        return (cards + columns - 1) / columns;
    }

    /** How tall every row together is. */
    public int contentHeight() {
        return rows() == 0 ? 0 : rows() * rowPitch() - gap;
    }

    /** The furthest down it scrolls: the last row whole, at the foot of the box. */
    public int deepest() {
        return Math.max(0, contentHeight() - room);
    }

    public boolean scrolls() {
        return deepest() > 0;
    }

    /** The scroll nearest this one that the grid can be at. */
    public int within(int scroll) {
        return Math.clamp(scroll, 0, deepest());
    }

    /** Where a card is, with the grid scrolled this far. Outside the box where it is scrolled out of it. */
    public Rect cellAt(int index, int scroll) {
        return new Rect(
                left + (index % columns) * (cardWidth + gap),
                top + (index / columns) * rowPitch() - scroll,
                cardWidth, cardHeight);
    }

    /** The first card any of which shows, counting whole rows. */
    public int firstShowing(int scroll) {
        // From the box's own edge rather than the first row's: what a stack leans into above the cards is still
        // box, and a row leaving through it is still partly on the screen.
        int above = scroll - (top - box.y()) - cardHeight;
        int row = above < 0 ? 0 : above / rowPitch() + 1;
        return Math.min(row * columns, Math.max(0, (rows() - 1) * columns));
    }

    /** The last card any of which shows, or -1 with no cards at all. */
    public int lastShowing(int scroll) {
        int row = Math.max(0, scroll + box.bottom() - top - 1) / rowPitch();
        return Math.min((row + 1) * columns, cards) - 1;
    }

    /** Which card this point is on, or -1 for the gaps, the margins and anything outside the box. */
    public int cardAt(int x, int y, int scroll) {
        if (!box.contains(x, y)) {
            return -1;
        }
        for (int index = firstShowing(scroll); index <= lastShowing(scroll); index++) {
            if (cellAt(index, scroll).contains(x, y)) {
                return index;
            }
        }
        return -1;
    }
}
