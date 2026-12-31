package dev.gathering.core.ui;

/**
 * Where every part of a "which one?" question goes: its answers in one or two columns, and the way out.
 * <p>Most of these have six answers and any window holds them. Two do not: a card that can make any of two
 * dozen tokens, and everything lying under one point of the board, which has no limit at all. Laid out
 * from the top down, those pushed Cancel off the bottom of the window and most of the answers after it,
 * with nothing on screen to say either was there.
 * <p>So the way out is always inside the panel, as many whole rows of answers as there is room for go above
 * it, and the rest scroll.
 * <p>Coordinates are GUI-scaled screen units, origin top left. Pure.
 *
 * @param across    how many answers stand side by side
 * @param rows      how many rows the answers make in all
 * @param rowsShown how many of those rows there is room for, never fewer than one
 * @param scrollbar down the right of the answers, or nothing when they all fit
 */
public record ChoiceLayout(Rect panel, int across, int rows, int rowsShown, Rect scrollbar, Rect cancel) {

    private static final int PANEL_WIDTH = 190;
    private static final int MARGIN = 10;
    private static final int ROW = 18;
    private static final int GAP = 4;

    /** Two to a row, which fits a land's name at the width a panel wants to be. */
    private static final int ACROSS = 2;

    /** Room either side of a label inside its button. */
    private static final int LABEL_ROOM = 8;

    /** Everything that is not an answer: the question, the way out, and the space around them. */
    private static final int AROUND = MARGIN * 2 + ROW * 2 + GAP * 2;

    public static int margin() {
        return MARGIN;
    }

    /**
     * Two answers to a row when every one of them fits half the panel, and one otherwise.
     * <p>All or none: "Plains" fits half and is two across, but "Lost Mine of Phandelver" does
     * not, and a pair of dungeons shrunk to fit sat beside "Undercity" at full size - four
     * buttons in three sizes of writing.
     */
    public static int acrossFor(int[] labelWidths) {
        int half = (PANEL_WIDTH - MARGIN * 2 - GAP * (ACROSS - 1)) / ACROSS;
        for (int wide : labelWidths) {
            if (wide + LABEL_ROOM > half) {
                return 1;
            }
        }
        return ACROSS;
    }

    /**
     * @param wanted how many answers to a row the labels would like - see {@link #acrossFor}
     */
    public static ChoiceLayout of(int screenWidth, int screenHeight, int answers, int wanted) {
        int count = Math.max(0, answers);
        int room = Math.max(0, screenHeight - MARGIN * 2 - AROUND) / (ROW + GAP);

        int across = Math.clamp(wanted, 1, ACROSS);
        // One to a row is taller. When they would not all fit that way, two across with shrunk
        // names is the better of the two: more of them are on screen at once.
        if (across == 1 && count > room) {
            across = ACROSS;
        }
        int rows = (count + across - 1) / across;
        int rowsShown = Math.clamp(rows, 1, Math.max(1, room));

        int height = AROUND + rowsShown * (ROW + GAP);
        Rect panel = new Rect((Math.max(1, screenWidth) - PANEL_WIDTH) / 2,
                Math.max(MARGIN, (screenHeight - height) / 2), PANEL_WIDTH, height);

        int top = panel.y() + MARGIN + ROW;
        Rect scrollbar = !ListScroll.scrolls(rows, rowsShown) ? Rect.NONE
                : new Rect(panel.right() - MARGIN - ListScreenLayout.SCROLLBAR, top,
                        ListScreenLayout.SCROLLBAR, rowsShown * (ROW + GAP) - GAP);
        Rect cancel = new Rect(panel.x() + MARGIN, top + rowsShown * (ROW + GAP) + GAP,
                panel.width() - MARGIN * 2, ROW);
        return new ChoiceLayout(panel, across, rows, rowsShown, scrollbar, cancel);
    }

    /** How many answers are on screen at once, less any the last row is short of. */
    public int answersShown() {
        return across * rowsShown;
    }

    /** Where the nth answer on screen goes, counting from the first one showing. */
    public Rect answerAt(int index) {
        if (index < 0 || index >= answersShown()) {
            return Rect.NONE;
        }
        int inner = panel.width() - MARGIN * 2
                - (scrollbar.isEmpty() ? 0 : ListScreenLayout.SCROLLBAR + ListScreenLayout.SCROLLBAR_GAP);
        int width = (inner - GAP * (across - 1)) / across;
        return new Rect(panel.x() + MARGIN + index % across * (width + GAP),
                panel.y() + MARGIN + ROW + index / across * (ROW + GAP), width, ROW);
    }
}
