package dev.gathering.client;

import dev.gathering.core.ui.TextScale;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

/**
 * Text that fits the space it was given.
 * <p>Minecraft's font draws at one size and runs straight off the end of whatever it does
 * not fit in, and in a mod full of card names - which are arbitrary text a player did not
 * choose and cannot shorten - that is not an edge case. So text shrinks to fit, and only
 * when shrinking any further would stop it being readable does it lose its tail to an
 * ellipsis instead.
 * <p>Client-only.
 */
public final class GuiText {

    /** Below this the font stops being legible, so trimming beats shrinking. */
    private static final float MINIMUM_SCALE = TextScale.SMALLEST;

    /**
     * How many times something has been drawn at a scale nobody asked for.
     * <p>Not a log line: a mistake like this happens every frame, and a log that says so a
     * hundred times a second is a log nobody reads. It is a number the scripted run reads at
     * the end and fails on, which is the only place that can see the whole mod being drawn.
     */
    private static int wrongScales;

    /** How many times text has been drawn at a scale outside the range anything here uses. */
    public static int wrongScales() {
        return wrongScales;
    }

    /**
     * Which of the mod's own lines have had their tails cut off.
     * <p>Trimming a card name is the job: those are arbitrary text nobody chose and a panel
     * cannot be built around the longest one in Magic. Trimming a line the mod wrote is not -
     * it is a label that has stopped saying what it was written to say, and the fix is more
     * room or fewer words rather than an ellipsis. So the two are counted apart, by whether
     * the line came from the language file.
     * <p>Keys rather than a count, because a count says something is wrong and a key says
     * which. Read by the scripted run at the end, which is the only place that sees the whole
     * mod drawn; a set, because a label too long is too long on every frame.
     */
    // statecheck: a record of this session's text, read by the scripted run
    private static final java.util.Set<String> trimmedCopy =
            new java.util.LinkedHashSet<>();

    /** The keys of any of the mod's own lines that had to be cut short. */
    public static java.util.Set<String> trimmedCopy() {
        return java.util.Set.copyOf(trimmedCopy);
    }

    /**
     * Notes a line that lost its tail, if it was one of ours.
     * <p>A translatable component is the mod talking; a literal is almost always a name out
     * of a card or a deck. A translatable with arguments counts as ours too - "Look: %s" that
     * does not fit is still a label nobody can read - and the key is enough to find it.
     */
    private static void noteTrim(Component text) {
        if (text.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents
                said) {
            trimmedCopy.add(said.getKey());
        }
    }

    private static final String ELLIPSIS = "...";

    private GuiText() {
    }

    /** Draws left-aligned at {@code x}, shrinking or trimming to sit inside {@code maxWidth}. */
    public static void draw(
            GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int maxWidth, int color) {
        drawFitted(graphics, font, text, x, y, maxWidth, color, NO_SHADOW);
    }

    /**
     * The same, for writing that sits on the board rather than on a panel.
     * <p>With a shadow behind it, which is the whole difference. Text on a panel has a flat
     * painted surface under it and needs nothing; text over the felt has whatever is on the
     * table under it - a card's art, a mat's edge, another player's cards - and a shadow is
     * what keeps a letter's shape when the thing behind it happens to be the same brightness.
     * It is what the game itself does for every word it draws over the world.
     * <p>Reported from a real session: the strip along the top of the table was a panel, and
     * the panel was in the way. Taking it off means the writing has to hold up on its own.
     */
    public static void drawOverTheBoard(
            GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int maxWidth, int color) {
        drawFitted(graphics, font, text, x, y, maxWidth, color, SHADOWED);
    }

    /** Whether a line is drawn with a shadow under it. Read at the two call sites above. */
    private static final boolean SHADOWED = true;
    private static final boolean NO_SHADOW = false;

    /** Draws centered on {@code centerX}, shrinking or trimming to sit inside {@code maxWidth}. */
    public static void drawCentered(
            GuiGraphicsExtractor graphics, Font font, Component text, int centerX, int y, int maxWidth, int color) {
        drawFitted(graphics, font, text,
                centerX - width(font, text, maxWidth) / 2, y, maxWidth, color, NO_SHADOW);
    }

    /**
     * Whether this text can be drawn into this width without losing its tail.
     * <p>Shrinking is allowed, down to the smallest size text is drawn at anywhere here; what
     * this answers is whether the ellipsis would be needed. For a row that has a shorter way
     * of saying the same thing, so it can choose one before it is cut rather than after.
     */
    public static boolean fitsWhole(Font font, Component text, int maxWidth) {
        return maxWidth > 0 && font.width(text) * MINIMUM_SCALE <= maxWidth;
    }

    /** How wide this text will actually be drawn, once fitted. */
    public static int width(Font font, Component text, int maxWidth) {
        return Math.min(Math.round(font.width(text) * askedScale()), Math.max(0, maxWidth));
    }

    /**
     * How big this player asked the mod's own writing to be, as a multiplier.
     * <p>A request rather than an instruction, and the difference is what makes it safe: every
     * line here is drawn into a width it has to fit, so asking for larger text gets larger text
     * wherever there is room and the ordinary fitting wherever there is not. Nothing can be
     * pushed out of a panel by turning this up, and a row that was already tight simply stays
     * the size it was.
     * <p>Clamped to the range the rest of the interface is built for, because this number
     * comes out of a file somebody can edit.
     * <p>Public because a panel has to be built big enough for the text it will hold. Measured
     * at one to one, a short label fits its column at full size while a long one is squeezed to
     * fit - one panel in two or three sizes, which the key list already learned to avoid.
     */
    public static float askedScale() {
        return TextScale.sane(ClientSettings.textScale() / 100f);
    }

    /**
     * How many lines this text needs at this width, so a panel can be built to hold it.
     * <p>Asked of the same wrapping {@link #drawWrapped} does, so a panel is never a line
     * short of the words it is about to be given.
     */
    public static int linesNeeded(Font font, Component text, int maxWidth) {
        return Math.max(1, font.split(text, Math.max(1, maxWidth)).size());
    }

    /**
     * Draws text over as many lines as it needs, each line centered, and says how tall it
     * came out.
     * <p>For a whole sentence in a box that may be narrower than it - a message in the middle
     * of an empty pile, say. Shrinking a sentence to fit one line makes it unreadable and
     * trimming it makes it untrue; breaking it costs a line of height and keeps every word.
     */
    public static int drawWrappedCentered(
            GuiGraphicsExtractor graphics, Font font, Component text, int centerX, int y, int maxWidth,
            int color) {
        int line = y;
        for (FormattedCharSequence row : font.split(text, Math.max(1, maxWidth))) {
            graphics.text(font, row, centerX - font.width(row) / 2, line, color, false);
            line += font.lineHeight + 1;
        }
        return line - y;
    }

    /**
     * A short label in a box, every word of it whole: on one line where it fits, as
     * {@link #drawCentered} draws it, and otherwise broken between words, each line centered, made
     * smaller only as far as its longest word and the box's height need, and never below the smallest
     * size text is drawn at anywhere.
     * <p>For a label standing in for a thing that is not there, in a box the thing's size - a card
     * whose details have not arrived, in a slot the size of a card. "Card info unavailable" on one
     * line in a draft slot would have to be smaller than anything here is drawn at, and cut short it
     * no longer says why the card is blank; broken between words, it says all of it.
     * <p>Cut short, and counted like any of the mod's lines that lose their tails, only where even
     * that cannot be done: a word wider than the box at the smallest size, or more lines than the box
     * is tall at it.
     */
    public static void drawWholeInBox(
            GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int width, int height,
            int color) {
        int centerX = x + width / 2;
        int lineY = y + height / 2 - font.lineHeight / 2;
        if (fitsWhole(font, text, width)) {
            drawCentered(graphics, font, text, centerX, lineY, width, color);
            return;
        }
        int widest = widestWord(font, text);
        float scale = widest <= 0 ? 0f : Math.min(askedScale(), (float) width / widest);
        // Smaller again while the rows come out taller than the box, down to the smallest size: smaller
        // letters fit more of the label on a row, so it takes fewer.
        while (scale >= MINIMUM_SCALE) {
            // A hair of slack, as in drawFitted: the room comes back from the float division a
            // fraction under the widest word, and the splitter would break that word in two.
            java.util.List<FormattedCharSequence> rows = font.split(text, (int) (width / scale + 0.01f));
            float tall = (rows.size() * (font.lineHeight + 1) - 1) * scale;
            if (tall <= height) {
                drawRows(graphics, font, rows, centerX, y + (height - tall) / 2f, scale, color);
                return;
            }
            scale = scale > MINIMUM_SCALE ? Math.max(MINIMUM_SCALE, scale * 0.9f) : 0f;
        }
        drawCentered(graphics, font, text, centerX, lineY, width, color);
    }

    /** Rows already broken, each centered on {@code centerX}, the first at {@code top}, all at one scale. */
    private static void drawRows(
            GuiGraphicsExtractor graphics, Font font, java.util.List<FormattedCharSequence> rows, int centerX, float top,
            float scale, int color) {
        if (!TextScale.isSane(scale)) {
            // Counted like any other line drawn at a size nobody asked for: see drawAt.
            wrongScales++;
            scale = TextScale.sane(scale);
        }
        graphics.pose().pushMatrix();
        graphics.pose().translate(centerX, top);
        graphics.pose().scale(scale, scale);
        int line = 0;
        for (FormattedCharSequence row : rows) {
            graphics.text(font, row, -font.width(row) / 2, line, color, false);
            line += font.lineHeight + 1;
        }
        graphics.pose().popMatrix();
    }

    /**
     * The widest stretch of this text with no space in it, in the font's pixels.
     * <p>Measured a styled piece at a time rather than on the flattened string, so a bold word is
     * measured as wide as it is drawn.
     */
    private static int widestWord(Font font, FormattedText text) {
        int[] widest = {0};
        int[] word = {0};
        text.visit((style, content) -> {
            int start = 0;
            for (int at = 0; at <= content.length(); at++) {
                boolean ended = at == content.length();
                if (ended || content.charAt(at) == ' ') {
                    if (at > start) {
                        word[0] += font.width(FormattedText.of(content.substring(start, at), style));
                    }
                    if (!ended) {
                        widest[0] = Math.max(widest[0], word[0]);
                        word[0] = 0;
                    }
                    start = at + 1;
                }
            }
            return java.util.Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
        return Math.max(widest[0], word[0]);
    }

    /** Draws text over as many lines as it needs, breaking on words. */
    public static void drawWrapped(
            GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int maxWidth, int color) {
        int line = y;
        for (FormattedCharSequence row : font.split(text, Math.max(1, maxWidth))) {
            graphics.text(font, row, x, line, color, false);
            line += font.lineHeight + 1;
        }
    }

    /**
     * The one size a whole set of labels should be drawn at, given the longest of them.
     * <p>Fitting each label to the space on its own gives a set in as many sizes as it has
     * lengths - "Draw" full size beside a squashed "Mulligan" - which reads as unfinished
     * however correct each one is. The set is measured from its longest and every member is
     * drawn at that.
     */
    public static float scaleForTheSet(Font font, Component longest, int room) {
        int width = font.width(longest);
        if (width <= 0 || room <= 0 || width <= room) {
            return 1f;
        }
        return Math.max(MINIMUM_SCALE, (float) room / width);
    }

    /**
     * The scale {@link #draw} and {@link #drawCentered} would give this text in this width,
     * before any trimming.
     * <p>For a row of buttons that has to agree on one size: each label is asked what it would
     * be drawn at alone, and the row takes the smallest.
     */
    public static float fittedScale(Font font, Component text, int maxWidth) {
        int width = font.width(text);
        if (width <= 0 || maxWidth <= 0) {
            return askedScale();
        }
        float asked = askedScale();
        if (width * asked <= maxWidth) {
            return asked;
        }
        if (width <= maxWidth) {
            return 1f;
        }
        return Math.max(MINIMUM_SCALE, (float) maxWidth / width);
    }

    /** Draws centered on {@code centerX} at exactly this scale, whatever the text's own width. */
    public static void drawCenteredAt(
            GuiGraphicsExtractor graphics, Font font, Component text, int centerX, int y,
            float scale, int color) {
        drawAt(graphics, font, text, centerX - font.width(text) * scale / 2f, y, scale, color);
    }

    /**
     * Draws with its right-hand end at {@code rightX}, at exactly this scale.
     * <p>For a column of labels that belongs to something to one side of it. Centering each
     * one in its own box gives a column with a ragged edge against the thing it names, and
     * the shorter the word the further it sits from what it is labeling - which reads as
     * the words having been dropped in rather than laid out.
     */
    public static void drawFlushRight(
            GuiGraphicsExtractor graphics, Font font, Component text, int rightX, int y,
            float scale, int color) {
        drawAt(graphics, font, text, rightX - font.width(text) * scale, y, scale, color);
    }

    /** Draws with its left-hand end at {@code leftX}, at exactly this scale. */
    public static void drawFlushLeft(
            GuiGraphicsExtractor graphics, Font font, Component text, int leftX, int y,
            float scale, int color) {
        drawAt(graphics, font, text, leftX, y, scale, color);
    }

    /**
     * One line at the size a panel decided for all its lines, or smaller if this one alone does not
     * fit across at it - never larger.
     * <p>For a panel of several lines: a short line enlarged on its own beside long ones that were
     * not is one panel in two sizes. Smaller than the set only when there is no other way to keep
     * the whole line, and cut short only below the smallest size text is drawn at anywhere.
     */
    public static void drawUpTo(
            GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int maxWidth, float scale,
            int color) {
        int width = font.width(text);
        if (width <= 0 || maxWidth <= 0) {
            return;
        }
        if (width * scale <= maxWidth) {
            drawAt(graphics, font, text, x, y, scale, color);
        } else if (width * MINIMUM_SCALE <= maxWidth) {
            drawAt(graphics, font, text, x, y, maxWidth / (float) width, color);
        } else {
            drawFitted(graphics, font, text, x, y, maxWidth, color, NO_SHADOW);
        }
    }

    /**
     * One line at exactly this size, left-aligned, with no fitting of its own.
     * <p>For a panel that has already decided one size for everything in it - see
     * {@code MenuFit}. Fitting each line to its own column instead gives a panel in as many
     * sizes as it has lengths, which reads as unfinished however correct each line is.
     */
    public static void drawExactly(
            GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, float scale,
            int color) {
        drawAt(graphics, font, text, x, y, scale, color);
    }

    private static void drawAt(
            GuiGraphicsExtractor graphics, Font font, Component text, float x, int y,
            float scale, int color) {
        if (!TextScale.isSane(scale)) {
            // Almost always an int width handed to the float scale parameter - the two ways
            // of drawing text here take the same number of arguments and differ in one
            // position, and Java widens the int without a word. Drawing carries on at a size
            // somebody can read, because a crash in a render loop is worse than a label an
            // eighth too small; the count is what the scripted run fails on. See TextScale.
            wrongScales++;
            scale = TextScale.sane(scale);
        }
        drawAt(graphics, font, Language.getInstance().getVisualOrder(text), x, y, scale, color);
    }

    /** The same, for text that has already been laid out - a trimmed line, say. */
    private static void drawAt(
            GuiGraphicsExtractor graphics, Font font, FormattedCharSequence sequence, float x, int y,
            float scale, int color) {
        if (!TextScale.isSane(scale)) {
            wrongScales++;
            scale = TextScale.sane(scale);
        }
        graphics.pose().pushMatrix();
        graphics.pose().translate(
                x, y + (font.lineHeight - font.lineHeight * scale) / 2f);
        graphics.pose().scale(scale, scale);
        graphics.text(font, sequence, 0, 0, color, false);
        graphics.pose().popMatrix();
    }

    /**
     * Draws at one size, cutting the tail off rather than shrinking to fit.
     * <p>The opposite trade to {@link #draw}, and it exists for writing that sits <em>on</em>
     * something whose size the player controls. Reported from the four-player session:
     * "writing on cards should not scale with scrolling out - stay one size". Shrinking is
     * right for a label in a panel, where the panel is the size it is and the label has to
     * live in it. It is wrong for a note on a card, where zooming out shrank every note on
     * the board toward illegible while the player was still being asked to read them - and a
     * word and a half at full size beats a whole sentence nobody can make out.
     * <p>Nothing at all below {@code leastWidth}, because a note trimmed to one letter and an
     * ellipsis is not information, it is a smudge on the card.
     */
    public static void drawTrimmed(
            GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int maxWidth,
            int leastWidth, int color) {
        drawTrimmedAt(graphics, font, text, x, y, maxWidth, leastWidth, 1f, color);
    }

    /**
     * The same, at a scale the caller chose.
     * <p>For writing that belongs to the thing it is on rather than to the screen: a note on a
     * card is drawn against the card's own size, so it grows and shrinks with it. Trimming
     * still happens at that scale, in the space the scaled letters actually take.
     */
    public static void drawTrimmedAt(
            GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int maxWidth,
            int leastWidth, float scale, int color) {
        if (maxWidth < leastWidth || scale <= 0f) {
            return;
        }
        int width = font.width(text);
        if (width == 0) {
            return;
        }
        // Everything below is in font pixels, so the room is measured there too and the whole
        // line is scaled once at the end.
        int room = Math.max(0, Math.round(maxWidth / scale));
        FormattedText shown = text;
        if (width > room) {
            noteTrim(text);
            shown = FormattedText.composite(
                    font.substrByWidth(text, Math.max(0, room - font.width(ELLIPSIS))),
                    FormattedText.of(ELLIPSIS));
        }
        drawAt(graphics, font, Language.getInstance().getVisualOrder(shown), x, y, scale, color);
    }

    /**
     * Works in {@link FormattedText} rather than in plain strings, so a bold or colored
     * component still arrives bold or colored after being shrunk or trimmed - flattening to
     * a string here would quietly drop the styling a caller went to the trouble of adding.
     */
    private static void drawFitted(
            GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int maxWidth, int color,
            boolean shadow) {
        if (maxWidth <= 0) {
            return;
        }
        int width = font.width(text);
        if (width == 0) {
            return;
        }
        float asked = askedScale();
        if (width * asked <= maxWidth) {
            if (asked == 1f) {
                graphics.text(font, text, x, y, color, shadow);
                return;
            }
            drawScaled(graphics, font,
                    Language.getInstance().getVisualOrder(text), x, y, asked, color, shadow);
            return;
        }
        if (width <= maxWidth) {
            // Asked for more than fits, but it fits at its own size, so it is drawn at its own
            // size. Somebody who turns text up does not want the rows that were already full
            // to start losing their tails to an ellipsis.
            graphics.text(font, text, x, y, color, shadow);
            return;
        }

        float scale = Math.max(MINIMUM_SCALE, (float) maxWidth / width);
        FormattedText shown = text;
        // A hair of slack: a line shrunk to exactly its room comes back from the float division a
        // fraction of a pixel wider than the room, and was cut to an ellipsis for it - "library 8"
        // drawn as "library ..." in a column it fitted.
        if (width * scale > maxWidth + 0.01f) {
            // Even at the smallest readable size it does not fit, so the tail goes.
            noteTrim(text);
            int room = Math.round(maxWidth / scale) - font.width(ELLIPSIS);
            shown = FormattedText.composite(
                    font.substrByWidth(text, Math.max(0, room)), FormattedText.of(ELLIPSIS));
        }
        FormattedCharSequence sequence = Language.getInstance().getVisualOrder(shown);

        drawScaled(graphics, font, sequence, x, y, scale, color, shadow);
    }

    /**
     * One line at exactly this scale, on the baseline the full-size line would have used.
     * <p>Shared by the two reasons a line is not drawn at one to one - it did not fit, or the
     * player asked for it bigger - so the two cannot disagree about where the baseline is. A
     * row drawn at a different height from its neighbors reads as broken however correct its
     * size is.
     */
    private static void drawScaled(
            GuiGraphicsExtractor graphics, Font font, FormattedCharSequence sequence,
            int x, int y, float scale, int color, boolean shadow) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y + (font.lineHeight - font.lineHeight * scale) / 2f);
        graphics.pose().scale(scale, scale);
        graphics.text(font, sequence, 0, 0, color, shadow);
        graphics.pose().popMatrix();
    }
}
