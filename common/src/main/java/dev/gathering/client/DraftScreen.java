package dev.gathering.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.gathering.client.GatheringSprites.Element;
import dev.gathering.core.card.CardIdentity;
import dev.gathering.core.draft.DraftView;
import dev.gathering.core.draft.DraftViewCodec;
import dev.gathering.core.draft.DrafterId;
import dev.gathering.core.draft.PickClock;
import dev.gathering.core.ui.PackLayout;
import dev.gathering.core.ui.Rect;
import dev.gathering.item.CardComponent;
import dev.gathering.item.CardItem;
import dev.gathering.network.CardSummary;
import dev.gathering.network.DraftPickPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * The pack in front of you, and the cards you have taken out of it.
 * <p>A draft is one decision made forty-five times, so the screen is the decision and almost
 * nothing else: the pack laid out face up, click what you want, take it. What everybody else
 * is doing is a line at the bottom rather than a panel, because the answer is always either
 * "still picking" or "waiting for you" and neither deserves a box.
 * <p>Nothing here knows what is in anybody else's pack, because nothing here was sent it.
 * <p>Client-only.
 */
public final class DraftScreen extends ChildScreen {

    private static final int LABEL = 0xFFE8E4DC;
    private static final int DIM = 0xFF9A9690;
    private static final int ACCENT = 0xFF6FD3E8;

    private static final int MARGIN = 14;
    private static final int GAP = 4;
    private static final int HEADER = 16;
    private static final int FOOTER = 26;

    /**
     * The largest a card is drawn, so a four-card pack is not blown up to fill the window.
     * <p>Only a ceiling. A full pack in a small window comes out smaller than this, because
     * every card being on screen matters more than any of them being large - and Alt reads
     * whichever one the cursor is on, at any size.
     */
    private static final int CARD_HEIGHT = 84;

    /** How wide the buttons under the cards are: Take, and the two below. */
    private static final int TAKE_BUTTON = 70;

    /** Held so the count of chosen cards can turn it on and off; null while the pool is up. */
    private net.minecraft.client.gui.components.Button takeButton;
    private static final int POOL_BUTTON = 78;

    /** Done, which closes the screen: the one way out that does not need Escape to be known. */
    private static final int DONE_BUTTON = 44;

    private final BlockPos pod;

    private DraftView view;

    /** Places in the pack this drafter has clicked, in the order they clicked them. */
    private final List<Integer> chosen = new ArrayList<>();

    /**
     * Whether a pick has gone to the server and nothing has come back since.
     * <p>One Take per answer. Pressed twice before the answer came - a double click, a key held - the
     * second went too, and when the first was the last pick the pod was waiting on, the packs had moved
     * by the time the second arrived and it was taken out of the next pack, unseen. The server refuses
     * a pick for a turn that has passed; this is the screen not sending one. Whatever comes back clears
     * it: the pod moving on, a neighbor's pick, or a refusal with the pack shown again - and so does a few
     * seconds of nothing, since the server drops some picks without a word.
     */
    private boolean pickSent;

    /** When the pick went, by this client's clock. */
    private long pickSentAt;

    /**
     * How long Take waits for an answer before it can be pressed again. The server drops a pick without a
     * word when its sender is out of reach of the table, and Take was then gray for good. Pressed again
     * after this, a pick for a turn that has passed is refused, so there is nothing to protect by waiting
     * longer.
     */
    private static final long ANSWER_EXPECTED_WITHIN = 3_000L;

    /** How many picks this screen has sent, for the scripted harness. */
    private int picksSent;

    /**
     * Whether the grid is showing what has been picked rather than what is on offer.
     * <p>The half of drafting the screen was missing. In paper you read your picks constantly
     * - the question a pack asks is "what am I building", and it cannot be answered by a
     * number. The cards were already on this client, sent with the pack; there was simply no
     * way to look at them.
     */
    private boolean showingPool;

    private Rect panel = Rect.NONE;
    private Rect grid = Rect.NONE;
    private Rect footerRow = Rect.NONE;

    /** How the pack was laid out to fit the window it is being drawn in. */
    private PackLayout laid = PackLayout.fit(1, 100, 100, GAP, CARD_HEIGHT);

    /** What the footer last actually wrote, for the scripted harness. */
    private String footerSaid = "";

    /**
     * Shows the pack that just arrived, opening the screen if it is not already up.
     * <p>Opening and refreshing are the same call, because from here they are the same event:
     * a pack arrived. Which of the two it is was decided by the server, which knows whether
     * this was somebody sitting down to draft or a neighbor picking.
     *
     * @param open false for an update, so a drafter who closed the screen to look something
     *             up is not dragged back to it every time anybody else picks
     */
    public static void show(BlockPos pod, byte[] written, boolean open, int secondsLeft) {
        DraftView view;
        try {
            view = DraftViewCodec.read(written);
        } catch (java.io.IOException unreadable) {
            // A pack this client cannot read is a pack it must not guess at. Saying so in the
            // log beats an empty screen that looks like a draft with nothing in it.
            org.slf4j.LoggerFactory.getLogger("Gathering")
                    .error("A draft pack will not open: {}", unreadable.getMessage());
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client.gui.screen() instanceof DraftScreen already && already.pod().equals(pod)) {
            already.update(view);
            already.clockFrom(secondsLeft);
            return;
        }
        if (!open) {
            return;
        }
        DraftScreen screen = new DraftScreen(pod, view, client.gui.screen());
        screen.clockFrom(secondsLeft);
        client.gui.setScreen(screen);
    }

    private DraftScreen(BlockPos pod, DraftView view, Screen back) {
        super(Component.translatable("screen.gathering.draft.title"), back);
        this.pod = pod;
        this.view = view;
    }

    /**
     * The pod moved on: a new pack, or a neighbor picking.
     * <p>The chosen cards are dropped whenever the pack itself changes, because a place in
     * one pack means a different card in the next - keeping them would turn "I had picked
     * that" into taking something nobody looked at.
     */
    public void update(DraftView updated) {
        boolean sameCards = view != null && view.myPack().equals(updated.myPack());
        this.view = updated;
        pickSent = false;
        if (!sameCards) {
            chosen.clear();
            // And back to the pack, because a pack is the one with a decision attached.
            // Left on the pool, a drafter reading their picks when the packs moved would be
            // looking at a screen with no cards to take and nothing saying one had arrived.
            showingPool = false;
        }
        rebuild();
    }

    public BlockPos pod() {
        return pod;
    }

    /** When the pick clock runs out, by this client's clock, or 0 for no clock. */
    private long clockEndsAt;

    private void clockFrom(int secondsLeft) {
        clockEndsAt = secondsLeft < 0 ? 0 : net.minecraft.util.Util.getMillis() + secondsLeft * 1000L;
    }

    /** Whole seconds left on the pick clock, or -1 when it is not counting for this drafter. */
    int clockShowing() {
        if (clockEndsAt == 0 || view.finished() || !canPick()) {
            return -1;
        }
        return (int) Math.max(0, (clockEndsAt - net.minecraft.util.Util.getMillis() + 999) / 1000);
    }

    @Override
    protected void init() {
        rebuild();
    }

    /** The cards the grid is laying out: the pack on offer, or the pool already taken. */
    private List<CardIdentity> onShow() {
        return showingPool ? pool : view.myPack().cards();
    }

    /**
     * The pool as it is read: by color, then by what a card costs, then by name.
     * <p>It came in the order it was picked, which is a diary and not a pool - thirty cards with the
     * colors shuffled through each other, and the question being asked of them is how many of one color
     * there are. Only the drawing is in this order; the pool itself is the server's.
     */
    private List<CardIdentity> pool = List.of();

    private void sortThePool() {
        List<CardIdentity> sorted = new ArrayList<>(view.myPool());
        sorted.sort(java.util.Comparator
                .comparingInt((CardIdentity card) -> summaryOf(card).map(DraftScreen::colorPlace).orElse(NOT_KNOWN))
                .thenComparingDouble(card -> summaryOf(card).map(CardSummary::manaValue).orElse(0d))
                .thenComparing(card -> summaryOf(card).map(CardSummary::name).orElse("")));
        pool = List.copyOf(sorted);
    }

    /** Where a card nobody has looked up yet goes, which is after all the ones that have been. */
    private static final int NOT_KNOWN = 100;

    /** White, blue, black, red, green; then more than one; then none, with lands last of all. */
    private static int colorPlace(CardSummary card) {
        if (card.front().typeLine().contains("Land")) {
            return 7;
        }
        return switch (card.colorIdentity().size()) {
            case 0 -> 6;
            case 1 -> Math.max(0, "WUBRG".indexOf(card.colorIdentity().iterator().next()));
            default -> 5;
        };
    }

    private void rebuild() {
        clearWidgets();
        sortThePool();
        int cards = Math.max(1, onShow().size());

        // Sized to fit rather than wrapped at a fixed card size. A pack is a comparison -
        // you are looking at all of it at once - so it must all be on screen, and a row of it
        // drawn under the edge of the panel is not a cramped pack but five cards nobody can
        // click. The cards shrink instead, down to whatever the window leaves.
        laid = PackLayout.fit(
                cards,
                this.width - MARGIN * 4,
                this.height - MARGIN * 4 - HEADER - FOOTER,
                GAP,
                CARD_HEIGHT);

        int gridWidth = laid.width(GAP);
        int gridHeight = laid.height(GAP);
        // As wide as the widest thing in it, not as wide as the cards. An empty pool lays out
        // as one card, and a panel built to that came out narrower than its own sentence and
        // its own buttons - which then drew over the edges of it and over whatever was behind.
        int wordsWidth = Math.max(
                this.font.width(headline()),
                this.font.width(footer()) + buttonsRoom());
        int width = Math.min(this.width - MARGIN * 2,
                Math.max(gridWidth, wordsWidth) + MARGIN * 2);
        int height = Math.min(this.height - MARGIN * 2,
                gridHeight + MARGIN * 2 + HEADER + FOOTER);
        panel = new Rect((this.width - width) / 2, (this.height - height) / 2, width, height);
        grid = new Rect(
                panel.x() + (panel.width() - gridWidth) / 2,
                panel.y() + MARGIN / 2 + HEADER,
                gridWidth,
                gridHeight);

        // Off the grid rather than off the panel, so the row under the cards cannot end up
        // drawn over the bottom row of them however the pack came out.
        footerRow = new Rect(panel.x() + MARGIN / 2, grid.bottom() + GAP * 2,
                panel.width() - MARGIN, 14);
        int right = footerRow.right();
        if (canPick() && !showingPool) {
            takeButton = addRenderableWidget(GatheringButtons.of(
                    right - TAKE_BUTTON, footerRow.y(), TAKE_BUTTON, footerRow.height(),
                    Component.translatable("screen.gathering.draft.take"), this::take));
            sayWhetherTakeWouldWork();
            right -= TAKE_BUTTON + 4;
        } else {
            takeButton = null;
        }
        // Always offered, even with nothing in the pool yet, because a button that appears
        // after the first pick is a button nobody knows was coming.
        addRenderableWidget(GatheringButtons.of(
                right - POOL_BUTTON, footerRow.y(), POOL_BUTTON, footerRow.height(),
                showingPool
                        ? Component.translatable("screen.gathering.draft.show_pack")
                        : Component.translatable("screen.gathering.draft.show_pool",
                                view.myPool().size()),
                this::togglePool));
        right -= POOL_BUTTON + 4;
        // A way out somebody can see. Between packs and once the draft is complete the screen held
        // only My picks, and leaving took Escape, which nothing on it said - every other panel the
        // table opens has one. Leftmost of the three, so a slip aimed at Take does not close it.
        // Closing is harmless: an update never reopens the screen, and the table brings it back.
        addRenderableWidget(GatheringButtons.of(
                right - DONE_BUTTON, footerRow.y(), DONE_BUTTON, footerRow.height(),
                Component.translatable("gui.done"), this::onClose));
    }

    /**
     * How much of the footer row the buttons take, leaving the rest for the sentence.
     * <p>Asked before they are made, because the panel has to be built wide enough to hold
     * them and they are placed from the panel. The buttons only - what the words need is
     * added by the one caller that cares, rather than folded in here and subtracted again by
     * the other, which is arithmetic that reads as a mistake even when it is not.
     */
    private int buttonsRoom() {
        return DONE_BUTTON + 4 + POOL_BUTTON + 4 + (canPick() && !showingPool ? TAKE_BUTTON + 4 : 0);
    }

    /**
     * Swaps the grid between the pack and the pool.
     * <p>The same grid rather than a second panel. A pack and a pool are the same thing to
     * look at - a spread of cards you are reading - and two boxes would mean deciding which
     * one is small, which is deciding which of them does not matter.
     */
    private void togglePool() {
        showingPool = !showingPool;
        GatheringButtons.clickSound();
        rebuild();
    }

    /** Whether this drafter still has a decision to make in front of them. */
    private boolean canPick() {
        return view != null && !view.finished() && !view.iHaveDeclared()
                && view.picksDueFromMe() > 0;
    }

    /**
     * Covered or closed, this screen hears nothing about the pod - an update arriving for a screen that
     * is not up is dropped - so it cannot know whether the pick it sent was answered. Back up, it lets
     * Take be pressed again: a pick for a turn that has passed is refused, and the refusal shows the pack
     * as it is now.
     */
    @Override
    public void removed() {
        pickSent = false;
        super.removed();
    }

    @Override
    public void tick() {
        super.tick();
        if (pickSent && net.minecraft.util.Util.getMillis() - pickSentAt >= ANSWER_EXPECTED_WITHIN) {
            pickSent = false;
            sayWhetherTakeWouldWork();
        }
    }

    private void take() {
        if (pickSent || !canPick() || chosen.size() != view.picksDueFromMe()) {
            return;
        }
        // With the turn the screen is showing, so a pick that arrives after the packs have moved is
        // refused rather than taken out of a pack nobody has looked at.
        ClientNetworking.send(new DraftPickPayload(pod, PickClock.turnOf(view), List.copyOf(chosen)));
        pickSent = true;
        pickSentAt = net.minecraft.util.Util.getMillis();
        picksSent++;
        GatheringButtons.clickSound();
        sayWhetherTakeWouldWork();
        // Not cleared here. The server decides whether the pick stood, and the view that
        // comes back is what says so - clearing now would show an empty selection over a
        // pack that has not moved, which reads as the click having been lost.
    }

    /**
     * Behind the widgets, not over them.
     * <p>Drawn after {@code super.extractRenderState}, which draws
     * every button, the panel painted over its own buttons, so what was left was the label
     * with no frame under it and no sign it could be pressed. {@code CountersScreen} hit this
     * and fixed it the same way; these two kept the bug.
     */
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        GatheringSprites.panel(graphics, panel.x(), panel.y(), panel.width(), panel.height());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);

        int clock = clockShowing();
        int clockRoom = 0;
        if (clock >= 0) {
            Component left = Component.translatable("screen.gathering.draft.clock", clock);
            clockRoom = this.font.width(left) + GAP * 2;
            graphics.text(this.font, left,
                    panel.x() + panel.width() - MARGIN / 2 - this.font.width(left), panel.y() + 5,
                    clock <= 10 ? 0xFFE8766F : ACCENT, false);
        }
        GuiText.draw(graphics, this.font, headline(),
                panel.x() + MARGIN / 2, panel.y() + 5, panel.width() - MARGIN - clockRoom, ACCENT);

        List<CardIdentity> cards = onShow();
        int hovered = cardUnder(mouseX, mouseY);
        for (int index = 0; index < cards.size(); index++) {
            // Nothing is marked as chosen while the pool is up: a place in the pool is not a
            // place in the pack, and lighting one up there would mark whichever card of
            // theirs happened to sit at the same index.
            drawCard(graphics, cards.get(index), slotOf(index),
                    index == hovered, !showingPool && chosen.contains(index));
        }
        // Only while there is another pack coming. A finished pod has the headline saying so
        // and the footer saying where the pool went, and a third sentence in the middle of an
        // empty box saying it again is a box repeating itself.
        if (cards.isEmpty() && (showingPool || !view.finished())) {
            GuiText.drawCentered(graphics, this.font,
                    showingPool
                            ? Component.translatable("screen.gathering.draft.pool_empty")
                            : Component.translatable("screen.gathering.draft.pack_coming"),
                    panel.x() + panel.width() / 2, grid.y() + grid.height() / 2 - 4,
                    panel.width() - MARGIN, DIM);
        }

        Component footer = footer();
        footerSaid = footer.getString();
        GuiText.draw(graphics, this.font, footer,
                footerRow.x(), footerRow.y() + (footerRow.height() - this.font.lineHeight) / 2,
                Math.max(1, footerRow.width() - buttonsRoom()), DIM);

        // What Alt reads, the same way every other card box here does it: the card under
        // the cursor is handed to the zoom overlay rather than drawn large by this screen.
        if (hovered >= 0) {
            ClientHoverState.setHovered(CardItem.of(CardComponent.of(cards.get(hovered))));
        } else {
            ClientHoverState.clear();
        }
    }

    /** What round it is and how many this pod picks at a time. */
    private Component headline() {
        if (view.finished()) {
            return Component.translatable("screen.gathering.draft.done");
        }
        return Component.translatable("screen.gathering.draft.round",
                view.round() + 1, view.rounds(), view.myPool().size());
    }

    /**
     * Who the pod is waiting on, which is the only thing anybody wants to know between packs.
     * <p>By count rather than by name. Naming them would be a list that changes every few
     * seconds and reads as pressure on whoever is last; the count answers the real question,
     * which is whether the hold-up is somebody else or yourself.
     */
    private Component footer() {
        if (showingPool) {
            return Component.translatable("screen.gathering.draft.pool_of", view.myPool().size());
        }
        if (view.finished()) {
            return Component.translatable("screen.gathering.draft.finished");
        }
        if (canPick()) {
            return Component.translatable("screen.gathering.draft.pick_this_many",
                    view.picksDueFromMe(), chosen.size());
        }
        return Component.translatable("screen.gathering.draft.waiting", view.waitingOn().size());
    }

    private void drawCard(
            GuiGraphicsExtractor graphics, CardIdentity card, Rect where, boolean hovered, boolean taken) {
        Optional<CardSummary> summary = summaryOf(card);
        if (summary.isPresent()) {
            CardInspectPanel.renderArt(
                    graphics, summary.get(), where.x(), where.y(), where.width(), where.height());
        } else {
            // A card whose details have not arrived was an empty recess and nothing else, so
            // a pack that had not caught up was fifteen identical black boxes and a player
            // being asked to pick one. Every other screen in the mod says it is waiting, or that
            // the card could not be found; this one is the screen where being unable to read a card actually costs something.
            GatheringSprites.inset(
                    graphics, where.x(), where.y(), where.width(), where.height());
            // Every word of it, broken between words where one line does not fit: a slot is as
            // narrow as a card, and on one line "Card info unavailable" was cut to "Card info ...".
            GuiText.drawWholeInBox(graphics, this.font,
                    ClientCardCache.get().unnamed(card.scryfallId()),
                    where.x() + 3, where.y() + 3, where.width() - 6, where.height() - 6, LABEL);
        }
        CardNameColors.mark(graphics, CardComponent.of(card), where.x(), where.y());
        if (taken) {
            GatheringSprites.draw(graphics, Element.CHOSEN_FILL,
                    where.x(), where.y(), where.width(), where.height());
        }
        if (hovered || taken) {
            GatheringSprites.draw(graphics, taken ? Element.FOCUS_RING : Element.HOVER_RING,
                    where.x(), where.y(), where.width(), where.height());
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (button == InputConstants.MOUSE_BUTTON_LEFT && canPick() && !showingPool) {
            int index = cardUnder((int) mouseX, (int) mouseY);
            if (index >= 0) {
                choose(index);
                return true;
            }
        }
        return super.mouseClicked(event, doubled);
    }

    /**
     * Clicking a card takes it, and clicking it again puts it back.
     * <p>In a pod that picks two, the third click replaces the oldest rather than being
     * ignored: a drafter who has chosen two and sees a third they prefer is changing their
     * mind, and making them un-click something first is a step that exists only because the
     * screen could not be bothered to work out what they meant.
     */
    private void choose(int index) {
        if (chosen.remove(Integer.valueOf(index))) {
            GatheringButtons.clickSound();
            sayWhetherTakeWouldWork();
            return;
        }
        chosen.add(index);
        while (chosen.size() > view.picksDueFromMe()) {
            chosen.remove(0);
        }
        GatheringButtons.clickSound();
        sayWhetherTakeWouldWork();
    }

    /**
     * Grays Take until the right number of cards is chosen.
     * <p>It used to be pressable at any count and return without a sound or a word, which is
     * the shape of a click being lost. The footer already says how many are due; the button
     * now agrees with it.
     */
    private void sayWhetherTakeWouldWork() {
        if (takeButton != null) {
            takeButton.active = view != null && !pickSent && chosen.size() == view.picksDueFromMe();
        }
    }

    private int cardUnder(int x, int y) {
        if (!grid.contains(x, y)) {
            return -1;
        }
        List<CardIdentity> cards = onShow();
        for (int index = 0; index < cards.size(); index++) {
            if (slotOf(index).contains(x, y)) {
                return index;
            }
        }
        return -1;
    }

    private Rect slotOf(int index) {
        return new Rect(
                grid.x() + (index % laid.columns()) * (laid.cardWidth() + GAP),
                grid.y() + (index / laid.columns()) * (laid.cardHeight() + GAP),
                laid.cardWidth(),
                laid.cardHeight());
    }

    private Optional<CardSummary> summaryOf(CardIdentity card) {
        return ClientCardCache.get().summary(CardComponent.of(card));
    }

    // --- hooks for the scripted harness ---

    /** What the footer last actually wrote, rather than what it would write if asked again. */
    String footerSaid() {
        return footerSaid;
    }

    /** Where a card in this pack is, so the harness can click the card and not a pixel. */
    Rect slotOfCard(int index) {
        return index < 0 || index >= onShow().size() ? Rect.NONE : slotOf(index);
    }

    /** Whether the grid is showing the pool rather than the pack, for the scripted harness. */
    boolean isShowingPool() {
        return showingPool;
    }

    /** How many cards are marked to be taken, which is what pressing take would send. */
    int chosenCount() {
        return chosen.size();
    }

    /** How many picks this screen has sent the server. */
    int picksSent() {
        return picksSent;
    }

    /** Whether Take can be pressed now, as the button shows it. */
    boolean takeIsActive() {
        return takeButton != null && takeButton.active;
    }

    DrafterId me() {
        return view.me();
    }

    DraftView showing() {
        return view;
    }
}
