package dev.gathering.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.gathering.core.ui.Rect;
import dev.gathering.item.CardComponent;
import dev.gathering.item.CardItem;
import dev.gathering.item.DeckComponent;
import dev.gathering.network.CardSummary;
import dev.gathering.network.SideboardEditPayload;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * Changing your deck between games.
 * <p>Two columns, deck on the left and sideboard on the right, and a card goes across when you
 * click it. That is the whole interaction, because that is the whole task: nobody sideboarding
 * between games of a match wants a deckbuilder, they want to swap four cards in ninety seconds
 * while the other player shuffles.
 * <p>Grouped by card with a count rather than listed one line per copy, because "3 Lightning
 * Bolt" is how anybody thinks about a deck and eleven identical rows of Mountain is not.
 * <p>Every change is sent as it happens and the server sends the deck back. There is no
 * confirm step: the deck the table is holding is the deck that will be played, so a screen
 * closed halfway through has still done exactly what it looked like it was doing.
 * <p>Client-only.
 */
public final class SideboardScreen extends ChildScreen implements CardPreviewHost {

    private static final int LABEL = 0xFFE8E4DC;
    private static final int DIM = 0xFF9A9690;
    private static final int ACCENT = 0xFF6FD3E8;

    private static final int MARGIN = 12;
    private static final int HEADER = 26;
    private static final int FOOTER = 24;
    private static final int ROW_HEIGHT = 12;
    private static final int GAP = 8;

    /** Where the card under the cursor is drawn, if there is room beside the columns. */
    private static final int PREVIEW_WIDTH = 130;

    private final BlockPos table;

    private DeckComponent deck;
    private int gameNumber;
    private int bestOf;

    private Rect mainboard = Rect.NONE;
    private Rect sideboard = Rect.NONE;
    private Rect preview = Rect.NONE;

    private int mainScroll;
    private int sideScroll;
    private CardComponent hovered;

    /**
     * The two columns, grouped by card, worked out when the deck changes.
     * <p>Not per frame. Both columns were grouped as they were drawn, which meant a map and
     * a list built twice a frame off a deck that only changes when the server says a card
     * moved - a hundred and twenty allocations a second to draw a list that had not moved.
     */
    private List<Entry> mainRows = List.of();
    private List<Entry> sideRows = List.of();

    /**
     * Opens the sideboard, or refreshes the one already open.
     * <p>Refreshing rather than reopening matters: every swap sends the deck back, and a
     * screen that was rebuilt each time would lose its scroll position after every single
     * card - which is most of the interaction.
     * <p>Both loaders come through here rather than each keeping their own copy of that rule,
     * and both get the same answer about where closing goes: back to the table if the player
     * was at it, which between games they were.
     */
    public static void open(BlockPos table, DeckComponent deck, int gameNumber, int bestOf) {
        Minecraft client = Minecraft.getInstance();
        if (client.gui.screen() instanceof SideboardScreen already) {
            already.update(deck, gameNumber, bestOf);
            return;
        }
        Screen back = client.gui.screen() instanceof TableScreen board && board.isAbout(table)
                ? client.gui.screen()
                : null;
        client.gui.setScreen(new SideboardScreen(table, deck, gameNumber, bestOf, back));
    }

    private SideboardScreen(BlockPos table, DeckComponent deck, int gameNumber, int bestOf,
            Screen back) {
        super(Component.translatable("screen.gathering.sideboard"), back);
        this.table = table;
        this.deck = deck;
        this.gameNumber = gameNumber;
        this.bestOf = bestOf;
        regroup();
    }

    /** A fresh copy of the deck from the server, after an edit landed. */
    private void update(DeckComponent updated, int game, int length) {
        this.deck = updated;
        this.gameNumber = game;
        this.bestOf = length;
        regroup();
    }

    private void regroup() {
        this.mainRows = groupedFor(DeckComponent.Section.MAINBOARD);
        this.sideRows = groupedFor(DeckComponent.Section.SIDEBOARD);
        askForNames();
    }

    /**
     * Asks for the names of everything listed here that this client cannot name.
     * <p>Sideboarding is the one screen that shows a whole deck without any of it having been
     * on a table, so nothing has pushed these names to this client. After a reconnect that
     * meant a deck of "Loading" between games - the moment a player most needs to read their
     * own list. The background scanner asks about loose cards and commanders, not about every
     * sleeved card in a deck, so this screen asks for its own.
     */
    private void askForNames() {
        if (deck == null) {
            return;
        }
        // Only what is still nameless, so a re-ask is the short list rather than the whole
        // deck again.
        java.util.List<java.util.UUID> printings = deck.distinctPrintings().stream()
                .filter(printing -> ClientCardCache.get().summary(printing).isEmpty())
                .toList();
        if (printings.isEmpty()) {
            this.askedAt = 0;
            return;
        }
        this.askedAt = System.currentTimeMillis();
        ClientNetworking.send(new dev.gathering.network.RequestCardMetadataPayload(printings));
    }

    /** When the last ask went out, or zero when there is nothing left to ask about. */
    private long askedAt;

    /**
     * How long to wait before asking again for names that never arrived.
     * <p>A request can be dropped: the server bounds how much lookup work one player may have
     * out, and a large deck opened while a table is busy can be over that budget. One
     * fire-and-forget send meant the answer was "Loading" until the screen was closed and
     * reopened - on the one screen where a player is reading their own list against the clock.
     */
    private static final long ASK_AGAIN_AFTER_MILLIS = 3000;

    /**
     * Asks again for whatever is still nameless.
     * <p>Not a poll: the ask stops the moment every card on the screen has a name, and the
     * gap is long enough that a busy server is not asked twice for work it is already doing.
     */
    @Override
    public void tick() {
        super.tick();
        if (askedAt != 0 && System.currentTimeMillis() - askedAt > ASK_AGAIN_AFTER_MILLIS) {
            askForNames();
        }
    }

    /** Whichever column that section is, already grouped. */
    private List<Entry> rowsOf(DeckComponent.Section section) {
        return section == DeckComponent.Section.SIDEBOARD ? sideRows : mainRows;
    }

    /** How many distinct cards are listed in the deck. For the scene that photographs this. */
    int listedDeck() {
        return mainRows.size();
    }

    /** The same for the sideboard. */
    int listedSideboard() {
        return sideRows.size();
    }

    /** The preview column is a picture. The words come from the read key. */
    @Override
    public boolean previewsTheText() {
        return false;
    }

    /** And there is no column at all on a narrow window. */
    @Override
    public boolean previewsTheArt() {
        return !preview.isEmpty();
    }

    @Override
    protected void init() {
        int top = MARGIN + HEADER;
        // Room kept for the hint, which now sits between the columns and the button rather
        // than at the bottom of the window under the hotbar.
        int bottom = this.height - MARGIN - FOOTER - hintHeight();
        int usable = this.width - MARGIN * 2;

        // The preview only gets a column when there is room for one. On a narrow window the
        // lists matter more, and the read key still works over any row.
        boolean roomForPreview = usable > PREVIEW_WIDTH + GAP * 2 + 220;
        int listsWidth = roomForPreview ? usable - PREVIEW_WIDTH - GAP : usable;
        int columnWidth = (listsWidth - GAP) / 2;

        mainboard = new Rect(MARGIN, top, columnWidth, bottom - top);
        sideboard = new Rect(mainboard.right() + GAP, top, columnWidth, bottom - top);
        preview = roomForPreview
                ? new Rect(sideboard.right() + GAP, top, PREVIEW_WIDTH, bottom - top)
                : Rect.NONE;

        addRenderableWidget(GatheringButtons.of(
                this.width / 2 - 60, this.height - MARGIN - FOOTER + 4, 120, 18,
                Component.translatable("screen.gathering.sideboard.done"), this::onClose));
    }

    // ---------------------------------------------------------------- render

    /**
     * The panel goes here, not in {@link #extractRenderState}: over the blurred world and under
     * every widget.
     * <p>Without one - which is how this screen shipped - the three columns floated on the sky
     * with chat showing between them.
     */
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        GatheringSprites.panel(graphics, MARGIN - 6, MARGIN - 6,
                this.width - (MARGIN - 6) * 2, this.height - (MARGIN - 6) * 2);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        hovered = null;
        ClientHoverState.clear();

        GuiText.drawCentered(graphics, this.font,
                Component.translatable("screen.gathering.sideboard.title", gameNumber, bestOf),
                this.width / 2, MARGIN, this.width - MARGIN * 2, LABEL);
        // And the same thing as a shape. "Before game 2 of 3" is a sentence you have to read;
        // a row of pips with one of three lit is where you are in the match at a glance, and
        // this screen is the one place in a match where that question is being asked.
        GatheringSprites.pips(graphics,
                (this.width - GatheringSprites.pipsWide(bestOf)) / 2,
                MARGIN + this.font.lineHeight + 3, gameNumber - 1, bestOf);

        drawColumn(graphics, mainboard, DeckComponent.Section.MAINBOARD, mainScroll, mouseX, mouseY,
                Component.translatable("screen.gathering.deck.mainboard", deck.entries().size()));
        drawColumn(graphics, sideboard, DeckComponent.Section.SIDEBOARD, sideScroll, mouseX, mouseY,
                Component.translatable("screen.gathering.deck.sideboard", deck.sideboard().size()));

        if (!preview.isEmpty()) {
            GatheringSprites.inset(graphics, preview.x(), preview.y(), preview.width(), preview.height());
            Optional<CardSummary> summary = summaryOf(hovered);
            if (summary.isPresent()) {
                CardInspectPanel.renderArt(graphics, summary.get(),
                        preview.x() + 3, preview.y() + 3, preview.width() - 6, preview.height() - 6);
            } else {
                // A recess the size of a card with nothing in it reads as a third column that
                // has broken, which is exactly what it looked like the first time anybody
                // photographed this screen. One line says what it is waiting for.
                GuiText.drawCentered(graphics, this.font,
                        Component.translatable("screen.gathering.sideboard.point_at_one"),
                        preview.x() + preview.width() / 2,
                        preview.y() + preview.height() / 2 - this.font.lineHeight / 2,
                        preview.width() - 8, DIM);
            }
        }

        // Above the Done button, not under the hotbar. Drawn at the bottom of the window it
        // came out over the hotbar and the button both, which made the one sentence that
        // explains the screen the least readable thing on it.
        GuiText.drawCentered(graphics, this.font,
                Component.translatable("screen.gathering.sideboard.hint"),
                this.width / 2, this.height - MARGIN - FOOTER - hintHeight() + GAP / 2,
                this.width - MARGIN * 2, DIM);
    }

    /** How much room the one-line instruction wants, kept out of the columns. */
    private int hintHeight() {
        return (this.font == null ? 9 : this.font.lineHeight) + GAP;
    }

    private void drawColumn(
            GuiGraphicsExtractor graphics, Rect area, DeckComponent.Section section, int scroll,
            int mouseX, int mouseY, Component heading) {
        // A recess, not a panel. The screen itself is the panel now, and a panel drawn on a
        // panel is a raised box on a raised box - the columns read as three loose slabs.
        GatheringSprites.inset(graphics, area.x(), area.y(), area.width(), area.height());
        GuiText.draw(graphics, this.font, heading, area.x() + 4, area.y() + 4, area.width() - 8, LABEL);

        int top = area.y() + 4 + this.font.lineHeight + 3;
        List<Entry> entries = rowsOf(section);
        for (int index = 0; index < entries.size(); index++) {
            int line = top + index * ROW_HEIGHT - scroll;
            if (!showsRow(area, top, line)) {
                continue;
            }
            Entry entry = entries.get(index);
            boolean over = mouseX >= area.x() && mouseX < area.right()
                    && mouseY >= line && mouseY < line + ROW_HEIGHT;
            if (over) {
                GatheringSprites.highlight(graphics, area.x() + 2, line, area.width() - 4, ROW_HEIGHT);
                hovered = entry.card();
                ClientHoverState.setHovered(CardItem.of(entry.card()));
            }
            GuiText.draw(graphics, this.font,
                    Component.literal(entry.count() + "  ").append(nameOf(entry.card())),
                    area.x() + 5, line + 2, area.width() - 10, over ? ACCENT : LABEL);
        }
    }

    /**
     * Whether a row at this height is drawn, and so whether it can be clicked.
     * <p>Strictly inside the list: the scroll moves in whole rows, so the slack of one
     * ROW_HEIGHT the old test allowed was exactly one scrolled-out row, drawn - with
     * its hover highlight - straight over the column heading.
     */
    private static boolean showsRow(Rect area, int top, int line) {
        return line >= top && line + ROW_HEIGHT <= area.bottom();
    }

    private Component nameOf(CardComponent card) {
        return summaryOf(card)
                .map(summary -> Component.literal(summary.name()))
                .map(Component.class::cast)
                .orElseGet(() -> ClientCardCache.get().unnamed(card));
    }

    // ----------------------------------------------------------------- input

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        // Left-click moves a card across - unlike the deck screen, where it takes the card out of the
        // deck; see DeckContentsScreen#mouseClicked. Any button used to: a
        // right-click or a side button on a mouse moved a card between the deck and the sideboard
        // too, which is not a gesture anybody expects to change a deck between games.
        if (button != InputConstants.MOUSE_BUTTON_LEFT) {
            return mainboard.contains((int) mouseX, (int) mouseY) || sideboard.contains((int) mouseX, (int) mouseY)
                    || super.mouseClicked(event, doubled);
        }
        if (clickColumn(mainboard, DeckComponent.Section.MAINBOARD, DeckComponent.Section.SIDEBOARD,
                mainScroll, (int) mouseX, (int) mouseY)) {
            return true;
        }
        if (clickColumn(sideboard, DeckComponent.Section.SIDEBOARD, DeckComponent.Section.MAINBOARD,
                sideScroll, (int) mouseX, (int) mouseY)) {
            return true;
        }
        return super.mouseClicked(event, doubled);
    }

    private boolean clickColumn(
            Rect area, DeckComponent.Section from, DeckComponent.Section to, int scroll, int x, int y) {
        if (!area.contains(x, y)) {
            return false;
        }
        int top = area.y() + 4 + this.font.lineHeight + 3;
        if (y < top) {
            // The heading. Integer division truncates toward zero, so a click up to a row's
            // height above the list still computed index 0 and quietly moved the top card.
            return true;
        }
        int index = (y - top + scroll) / ROW_HEIGHT;
        List<Entry> entries = rowsOf(from);
        if (index < 0 || index >= entries.size() || !showsRow(area, top, top + index * ROW_HEIGHT - scroll)) {
            // Still ours: a click on a column's empty space should not fall through to
            // whatever is underneath. The strip under the last whole row is empty space too: the
            // next row starts in it and is not drawn, so a click there moved a card nobody could see.
            return true;
        }
        GatheringButtons.clickSound();
        ClientNetworking.send(new SideboardEditPayload(table, from, to, entries.get(index).card()));
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        // At least one row per gesture in the direction asked. Casting the delta to int
        // first threw away a trackpad's fractional notches, so precision scrolling did
        // nothing at all.
        int rows = (int) Math.round(-scrollY);
        if (rows == 0 && scrollY != 0) {
            rows = scrollY > 0 ? -1 : 1;
        }
        int step = rows * ROW_HEIGHT;
        if (mainboard.contains((int) mouseX, (int) mouseY)) {
            mainScroll = clampScroll(mainScroll + step, mainboard, DeckComponent.Section.MAINBOARD);
            return true;
        }
        if (sideboard.contains((int) mouseX, (int) mouseY)) {
            sideScroll = clampScroll(sideScroll + step, sideboard, DeckComponent.Section.SIDEBOARD);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private int clampScroll(int wanted, Rect area, DeckComponent.Section section) {
        int rows = rowsOf(section).size();
        int visible = (area.height() - 4 - this.font.lineHeight - 7) / ROW_HEIGHT;
        int content = Math.max(0, (rows - visible) * ROW_HEIGHT);
        return Math.max(0, Math.min(content, wanted));
    }

    // -------------------------------------------------------------- grouping

    /**
     * A section as "3 Lightning Bolt" rather than as three lines saying Lightning Bolt.
     * <p>Insertion-ordered, so a card that moves across and back lands where it was rather
     * than at the bottom - which matters when you are doing this against a clock and looking
     * for the row you just clicked.
     */
    private List<Entry> groupedFor(DeckComponent.Section section) {
        Map<CardComponent, Integer> counts = new LinkedHashMap<>();
        for (CardComponent card : deck.section(section)) {
            counts.merge(card, 1, Integer::sum);
        }
        List<Entry> entries = new ArrayList<>(counts.size());
        counts.forEach((card, count) -> entries.add(new Entry(card, count)));
        return entries;
    }

    private Optional<CardSummary> summaryOf(CardComponent card) {
        return card == null ? Optional.empty() : ClientCardCache.get().summary(card);
    }


    private record Entry(CardComponent card, int count) {
    }
}
