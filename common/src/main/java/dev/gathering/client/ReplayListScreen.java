package dev.gathering.client;

import dev.gathering.network.ReplayListPayload;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * The games this server still has, newest first.
 * <p>A row is who played and when, because that is how anybody looks for a game they were in:
 * nobody remembers a game by its length. Clicking one starts watching it - there is no second
 * confirming step, since the way out of a replay is the same Escape as everywhere else.
 * <p>Client-only.
 */
public final class ReplayListScreen extends Screen {

    private static final int MARGIN = 16;
    private static final int PADDING = 10;
    private static final int GAP = 4;
    private static final int ROW_HEIGHT = 20;
    private static final int PANEL_WIDTH = 300;

    private static final int DIM = 0xFF9A9690;

    /** Local time, to the minute. A replay is looked for by "before dinner", not by seconds. */
    private static final DateTimeFormatter WHEN =
            DateTimeFormatter.ofPattern("d MMM HH:mm");

    private final List<ReplayListPayload.Game> games;

    private int scroll;

    private ReplayListScreen(List<ReplayListPayload.Game> games) {
        super(Component.translatable("screen.gathering.replays"));
        this.games = List.copyOf(games);
    }

    public static void accept(ReplayListPayload listed) {
        Minecraft client = Minecraft.getInstance();
        client.gui.setScreen(new ReplayListScreen(listed.games()));
    }

    private int panelWidth() {
        return Math.min(PANEL_WIDTH, this.width - MARGIN * 2);
    }

    private int panelLeft() {
        return (this.width - panelWidth()) / 2;
    }

    private int panelTop() {
        return (this.height - panelHeight()) / 2;
    }

    private int listTop() {
        return panelTop() + PADDING + this.font.lineHeight * 2 + GAP + 2;
    }

    private int panelHeight() {
        int wanted = PADDING * 2 + this.font.lineHeight * 2 + GAP + 2
                + Math.max(1, rowsThatFit()) * (ROW_HEIGHT + GAP) + GAP * 3 + ROW_HEIGHT;
        return Math.min(wanted, this.height - MARGIN * 2);
    }

    private int rowsThatFit() {
        int room = this.height - MARGIN * 2 - PADDING * 2 - this.font.lineHeight * 2 - GAP - 2
                - ROW_HEIGHT - GAP * 3;
        return Math.max(1, Math.min(Math.max(1, games.size()), room / (ROW_HEIGHT + GAP)));
    }

    @Override
    protected void init() {
        int width = panelWidth() - PADDING * 2;
        int left = panelLeft() + PADDING;
        int showing = rowsThatFit();
        this.scroll = Math.max(0, Math.min(this.scroll, Math.max(0, games.size() - showing)));

        for (int row = 0; row < showing && this.scroll + row < games.size(); row++) {
            ReplayListPayload.Game game = games.get(this.scroll + row);
            addRenderableWidget(GatheringButtons.of(
                    left, listTop() + row * (ROW_HEIGHT + GAP), width, ROW_HEIGHT,
                    Component.literal(label(game)), () -> watch(game)));
        }

        addRenderableWidget(GatheringButtons.of(
                left, listTop() + showing * (ROW_HEIGHT + GAP) + GAP * 2, width, ROW_HEIGHT,
                Component.translatable("screen.gathering.replays.close"), this::onClose));
    }

    /** "Chris, Sam - 12 Mar 21:40". The names first, because that is what is scanned for. */
    private String label(ReplayListPayload.Game game) {
        String when = WHEN.format(Instant.ofEpochMilli(game.when()).atZone(ZoneId.systemDefault()));
        return game.players() + "  -  " + when;
    }

    private void watch(ReplayListPayload.Game game) {
        ClientReplay.watch(game.id());
    }

    /**
     * Keeps the wait for the first frame going.
     * <p>The replay screen ticks this once it is up, but nothing did while the list was - so a game whose
     * first frame was lost was never asked for again, and the row that had been pressed did nothing ever after.
     */
    @Override
    public void tick() {
        super.tick();
        ClientReplay.tick();
    }

    /**
     * Leaving the list gives up whatever was being waited for.
     * <p>Unless what is opening is the replay itself: the frame arrives, opens the table
     * screen, and this screen is removed as part of that. Without the guard, picking a game
     * would cancel the very watch that opened it.
     * <p>Asked of the replay controller rather than of {@code Minecraft.screen}, which was
     * the first attempt and cannot work: {@code setScreen} calls this method before it
     * assigns the new screen, so the field still held this list every time, the guard never
     * fired, and every normal opening canceled itself. The controller knows whether it is
     * the one doing the removing; the screen field only knows what has already happened.
     */
    @Override
    public void removed() {
        if (!ClientReplay.isOpeningTheReplay()) {
            ClientReplay.stop();
        }
        super.removed();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int showing = rowsThatFit();
        if (dev.gathering.core.ui.ListScroll.scrolls(games.size(), showing)) {
            int wanted = dev.gathering.core.ui.ListScroll.after(
                    this.scroll, games.size(), showing, scrollY);
            if (wanted != this.scroll) {
                this.scroll = wanted;
                rebuildWidgets();
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        Prompts.panel(graphics, new dev.gathering.core.ui.Rect(
                panelLeft(), panelTop(), panelWidth(), panelHeight()));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        int inner = panelWidth() - PADDING * 2;
        GuiText.drawCentered(graphics, this.font, getTitle(),
                panelLeft() + panelWidth() / 2, panelTop() + PADDING, inner, 0xFFFFFFFF);
        GuiText.drawCentered(graphics, this.font,
                Component.translatable(games.isEmpty()
                        ? "screen.gathering.replays.none"
                        : "screen.gathering.replays.note"),
                panelLeft() + panelWidth() / 2,
                panelTop() + PADDING + this.font.lineHeight + 1, inner, DIM);

        // A shelf holds sixty-four games and a window holds five of them. Without this the
        // rest are reachable only by somebody who thought to try the wheel on a list that
        // gave no sign of having anything below it.
        int below = games.size() - rowsThatFit() - this.scroll;
        if (below > 0) {
            GuiText.drawCentered(graphics, this.font,
                    Component.translatable("screen.gathering.replays.more", below),
                    panelLeft() + panelWidth() / 2,
                    listTop() + rowsThatFit() * (ROW_HEIGHT + GAP) + 1, inner, DIM);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** How many games this screen is showing. For the scene that photographs it. */
    int listed() {
        return Math.min(games.size(), rowsThatFit());
    }
}
