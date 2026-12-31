package dev.gathering.client;

import dev.gathering.core.card.Sleeve;
import dev.gathering.core.game.SeatId;
import dev.gathering.core.game.visibility.GameView;
import dev.gathering.core.game.visibility.SeatView;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/**
 * Drawing the back of a card, in whatever the deck it came from is sleeved in.
 * <p>One place, because a face-down card is drawn in nine or ten of them - a pile's top, a
 * hand seen from across the table, a stack being carried, a permanent turned over - and a
 * sleeve that only some of those knew about would be a table where a player's cards changed
 * appearance depending on where they were sitting.
 * <p>How a sleeve is built: one gray texture, multiplied by the sleeve's color, with the
 * game's own item or block art printed on it for the ones that carry a picture. That is why
 * there are two files rather than twenty-five - and why the pictures are Minecraft's rather
 * than ours, which is the only art in the mod that is not.
 * <p>Client-only.
 */
public final class CardSleeves {

    /** The gray sleeve every colored one is a tint of. */
    private static final Identifier PLAIN = Identifier.fromNamespaceAndPath(
            dev.gathering.Gathering.MOD_ID, "textures/card/sleeve.png");

    /**
     * How much of the card's width the printed picture takes.
     * <p>Under half. A sleeve is read across a table at the size of a thumbnail, and a picture
     * filling the card would be a card whose picture is the only thing on it - the color, which
     * is what actually tells one player's cards from another's, would be a border.
     */
    private static final float EMBLEM_SPAN = 0.44f;

    private CardSleeves() {
    }

    /** What that seat's cards look like from behind, or the ordinary back if there is no seat. */
    public static Sleeve of(GameView board, SeatId owner) {
        if (board == null || owner == null) {
            return Sleeve.DEFAULT;
        }
        SeatView seat = board.seat(owner);
        return seat == null ? Sleeve.DEFAULT : seat.sleeve();
    }

    /** Draws the back of a card, filling that rectangle. */
    public static void draw(GuiGraphicsExtractor graphics, Sleeve sleeve, int x, int y, int width, int height) {
        Sleeve drawn = sleeve == null ? Sleeve.DEFAULT : sleeve;
        if (drawn.isPrinted()) {
            rounded(graphics, CardFaceRenderer.CARD_BACK, x, y, width, height, 0xFFFFFFFF);
            return;
        }

        rounded(graphics, PLAIN, x, y, width, height, 0xFF000000 | drawn.tint());

        if (!drawn.hasEmblem()) {
            return;
        }
        int span = Math.max(1, Math.round(width * EMBLEM_SPAN));
        int left = x + (width - span) / 2;
        int top = y + (height - span) / 2;
        graphics.blit(emblem(drawn), left, top, left + span, top + span, 0f, 1f, 0f, 1f);
    }

    /**
     * How round a card's corner is, as a fraction of its width.
     * <p>A Magic card is 63mm across with a corner of about 3mm, which is where this comes from.
     * A fraction rather than a number of pixels, because the same card is drawn at a dozen sizes
     * on one screen and a fixed radius would be a nick on the big one and a bite out of the small.
     */
    private static final float CORNER = 3f / 63f;

    /**
     * Draws a card back with its corners taken off.
     * <p>The two textures are square, and they are the owner's, so the shape is made here. A face
     * has come rounded all along - the art arrives with its corners already transparent - so a
     * face-down card beside a face-up one was the only square thing on the table.
     * <p>Drawn as a stack of rows: the middle in one piece, and each row of a corner as its own
     * slice inset by how far the curve has come in. One element of the screen for all of them,
     * which matters because a board can hold sixty face-down cards and this runs on every one of
     * them every frame.
     */
    private static void rounded(GuiGraphicsExtractor graphics, Identifier texture,
            int x, int y, int width, int height, int color) {
        GuiMesh back = GuiMesh.pictured(graphics, texture);
        // Nought where the card is too small for a corner to be anything but a missing pixel, and
        // then this is the whole of it. Otherwise everything between the curves, which on any card
        // worth drawing is nearly all of it.
        int radius = radiusFor(width, height);
        slice(back, x, y, width, height, 0, radius, width, height - radius * 2, color);
        for (int row = 0; row < radius; row++) {
            int inset = insetAt(radius, row);
            int across = width - inset * 2;
            if (across <= 0) {
                continue;
            }
            slice(back, x, y, width, height, inset, row, across, 1, color);
            slice(back, x, y, width, height, inset, height - 1 - row, across, 1, color);
        }
        back.draw();
    }

    /** One piece of the back, cut out of the picture where it lies on the card. */
    private static void slice(GuiMesh back, int x, int y, int width, int height,
            int left, int top, int across, int down, int color) {
        float u1 = left / (float) width;
        float u2 = (left + across) / (float) width;
        float v1 = top / (float) height;
        float v2 = (top + down) / (float) height;
        back.point(x + left, y + top, u1, v1, color)
                .point(x + left, y + top + down, u1, v2, color)
                .point(x + left + across, y + top + down, u2, v2, color)
                .point(x + left + across, y + top, u2, v1, color);
    }

    /**
     * How far in the curve has come at this row of a corner, in pixels.
     * <p>The quarter circle the corner is, measured at the middle of the row rather than its edge,
     * so a one-pixel radius takes one pixel off and not two. Row nought is the outermost.
     */
    static int insetAt(int radius, int row) {
        // Measured at the middle of the row, and rounded rather than floored, so the innermost
        // row of the curve comes out flush with the card's side. Floored, it stopped a pixel
        // short all the way down and the card had a hairline notch instead of a corner.
        double up = radius - row - 0.5;
        return radius - (int) Math.round(Math.sqrt(Math.max(0d, (double) radius * radius - up * up)));
    }

    /**
     * How round a card of this size is drawn, in pixels, or nought if it is too small to round.
     * <p>Two is the smallest corner worth having. One takes nothing off at all - the curve of a
     * single pixel is a single pixel - and would cost two extra draws a card to do it.
     */
    static int radiusFor(int width, int height) {
        int radius = Math.round(width * CORNER);
        return radius < 2 || height < radius * 2 || width < radius * 2 ? 0 : radius;
    }

    /**
     * The picture printed on a sleeve, as a resource. Vanilla's, named by the sleeve itself.
     * <p>Parsed once per sleeve. This is asked for every face-down card with an emblem every
     * frame, and parsing splits the string and validates every character of it - sixty cards
     * face down was sixty of those a frame for an answer that never changes.
     */
    public static Identifier emblem(Sleeve sleeve) {
        return EMBLEMS.computeIfAbsent(sleeve, each -> Identifier.parse(each.emblem()));
    }

    /** Each sleeve's emblem, parsed the first time it is drawn. */
    // statecheck: parsed resource names, the same on every server
    private static final java.util.Map<Sleeve, Identifier> EMBLEMS =
            java.util.Collections.synchronizedMap(new java.util.EnumMap<>(Sleeve.class));
}
