package dev.gathering.client;

import dev.gathering.client.GatheringSprites.Element;
import dev.gathering.core.card.Rarity;
import dev.gathering.core.ui.PackGlow;
import dev.gathering.core.ui.PackLayout;
import dev.gathering.core.ui.Rect;
import dev.gathering.core.ui.PackWrapper;
import dev.gathering.item.CardComponent;
import dev.gathering.network.CardSummary;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Opening a booster by hand.
 * <p>The pack comes to the middle of the screen and stays sealed until somebody tears it.
 * Take hold of the corner, drag across, and the wrapper comes apart where the cursor goes -
 * and light comes out of the tear before a single card is shown, yellow for a rare inside and
 * orange for a mythic. That moment is what a booster is for, and everything here exists to
 * put it before the cards rather than after them.
 * <p>Nothing on this screen decides anything. The cards were drawn and written down as the
 * player's before it opened, and come out into the inventory as the wrapper comes off - or when
 * the screen closes, or on the next join after a disconnect - so nothing done here costs anybody
 * a card. What it does is let you find out.
 * <p>Client-only.
 */
public final class PackOpeningScreen extends Screen {

    /** How big the pack is drawn, as a fraction of the shorter side of the window. */
    private static final double PACK_HEIGHT = 0.62;

    /**
     * The shape of the wrapper, which is the shape of the wrapper's own picture: twelve pixels of printed
     * bag across sixteen down. It was 0.66, so opening a pack squashed it a tenth narrower than the one in
     * the hand that was just clicked, which is what the owner saw stretch (2026-09-16).
     */
    private static final double PACK_SHAPE = dev.gathering.core.ui.PackWrapper.shape();

    /**
     * How deep the torn strip is, as a fraction of the pack's height - and so where the crimp ends and the
     * body begins, because that is where a pack tears. Four of the wrapper's sixteen rows are crimp.
     */
    private static final double CRIMP = dev.gathering.core.ui.PackWrapper.crimp();

    /** How the cards are laid out once the wrapper is off. */
    private static final int GAP = 4;

    /** Done, centered under everything else, in a strip of its own the cards are laid out above. */
    private static final int DONE_WIDTH = 80;
    private static final int DONE_HEIGHT = 20;

    /** How much of the bottom of the window is kept for the count line and Done. */
    private static final int BELOW_THE_CARDS = DONE_HEIGHT + 30;

    private net.minecraft.client.gui.components.Button doneButton;
    private static final int MARGIN_PIXELS = 16;

    private final String setCode;
    private final String kind;
    private final List<CardComponent> cards;

    /**
     * The wrapper itself, as a sheet of foil that tears where it is pulled.
     * <p>It was a tear that ran along a line the mod drew, with the hand only saying how far along it had
     * got. The owner asked for the real thing (2026-09-16): take hold of the wrapper and pull, and it
     * comes apart where you pulled it. See {@link dev.gathering.core.ui.PackCloth}, which is all of the
     * arithmetic and none of the pixels.
     */
    private dev.gathering.core.ui.PackCloth cloth = new dev.gathering.core.ui.PackCloth(0L);

    /** The keyboard's hand on it. See {@link #keyPressed}. */
    private final dev.gathering.core.ui.PackPull pull = new dev.gathering.core.ui.PackPull();

    /** When the last frame was, so the sheet is run forward by however long actually passed. */
    private long lastFrame;
    private List<CardComponent> revealed = List.of();

    /**
     * Going through the pack a card at a time, between the wrapper coming off and the spread.
     * <p>Null until the pack is open. The owner asked for the whole ceremony (2026-09-16): a stack you
     * thumb through rather than a grid that hands you every answer at once.
     */
    private PackTurning turning;

    // Named for the pack rather than for the screen: Screen has width and height of its own,
    // and a field here called either would shadow it silently.
    private int packX;
    private int packY;
    private int packWidth;
    private int packHeight;

    /**
     * What color comes out of the tear, and whether that answer is final.
     * <p>Worked out from the summaries this client holds, which arrive in the packets just
     * ahead of the pack - so almost always before the screen opens, and not always. Until
     * every card in the pack has one it is worked out again each frame, because a pack that
     * decided it had nothing worth glowing about before its cards arrived would sit there
     * dark through the one moment the whole ceremony exists for.
     */
    private int glow;
    private boolean glowSettled;

    /** When the glow was last worked out while some card was still unnamed. */
    private long glowAskedAt;

    /** How often, in milliseconds, an unsettled glow is worked out again. */
    private static final long GLOW_ASKED_EVERY = 250L;

    /** The card under the cursor in the spread, and the stack made for it, kept across frames. */
    private CardComponent hoveredCard;
    private net.minecraft.world.item.ItemStack hoveredStack = net.minecraft.world.item.ItemStack.EMPTY;

    /**
     * Where the revealed cards were last drawn.
     * <p>Kept rather than worked out again, so the scripted run can put a cursor on a card
     * using the numbers the drawing used rather than a second copy of the same arithmetic
     * that could disagree with it.
     */
    private PackLayout grid;
    private int gridLeft;
    private int gridTop;

    public PackOpeningScreen(String setCode, String kind, List<CardComponent> cards) {
        this(setCode, kind, cards, "", null);
    }

    /**
     * The same, for a pack whose cards wait under its wrapper until it is torn.
     *
     * @param wrapper the server's token for them, or blank when they were handed over already
     * @param back    the screen to go back to when this one is closed, or null for none
     */
    public PackOpeningScreen(String setCode, String kind, List<CardComponent> cards, String wrapper, Screen back) {
        super(Component.translatable("screen.gathering.pack_opening"));
        this.back = back;
        this.wrapper = wrapper == null ? "" : wrapper;
        this.setCode = setCode == null ? "" : setCode;
        this.kind = kind == null ? "" : kind;
        this.cards = cards == null ? List.of() : List.copyOf(cards);
        settleGlow();
    }

    /** The glow, and whether every card has been named yet. */
    private void settleGlow() {
        List<Rarity> rarities = new ArrayList<>(cards.size());
        for (CardComponent card : cards) {
            ClientCardCache.get().summary(card)
                    .map(CardSummary::rarity)
                    .ifPresent(rarities::add);
        }
        glow = PackGlow.forPack(rarities);
        glowSettled = rarities.size() == cards.size();
    }

    @Override
    protected void init() {
        int shorter = Math.min(this.width(), this.height());
        this.packHeight = (int) (shorter * PACK_HEIGHT);
        this.packWidth = (int) (this.packHeight * PACK_SHAPE);
        this.packX = (this.width() - this.packWidth) / 2;
        this.packY = (this.height() - this.packHeight) / 2;
        // Kept across a resize: a pack half torn when somebody dragged the window is still
        // half torn, and starting it again would be the window eating their progress.
        // A resize keeps the wrapper as it stands: the sheet lives in its own space, nought to one
        // across and down, so where it has been torn to does not depend on how big the window is.
        if (cloth.isUntouched()) {
            cloth = new dev.gathering.core.ui.PackCloth(seed());
        }

        // A way out somebody can see. Leaving loses nothing at any stage - closing the screen
        // tells the server the pack is open, and the cards come - but the only exit was the
        // escape key, which is a rule nobody was told.
        doneButton = addRenderableWidget(GatheringButtons.of(
                (this.width() - DONE_WIDTH) / 2, this.height() - DONE_HEIGHT - 8, DONE_WIDTH, DONE_HEIGHT,
                net.minecraft.network.chat.Component.translatable("gui.done"), this::onClose));
    }

    private int width() {
        return this.minecraft == null ? 320 : this.minecraft.getWindow().getGuiScaledWidth();
    }

    private int height() {
        return this.minecraft == null ? 240 : this.minecraft.getWindow().getGuiScaledHeight();
    }

    /** Every pack tears its own way, and the same pack the same way each frame. */
    private long seed() {
        long mixed = setCode.hashCode() * 31L + kind.hashCode();
        for (CardComponent card : cards) {
            mixed = mixed * 31L + card.hashCode();
        }
        return mixed;
    }

    /** The dark room the pack is opened in, under the widgets rather than over them. */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        GatheringSprites.draw(graphics, Element.PACK_BACKDROP, 0, 0, width(), height());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // The background first, and only once. Drawing the pack and then calling up to the
        // superclass paints the menu background straight over it - which came out as a pack
        // behind frosted glass, and was only ever going to be found by looking at a picture.
        // The backing lives in renderBackground now; the buttons go down last, over the cards, so
        // Done is never behind the pack or anything that came out of it.
        renderBackground(graphics, mouseX, mouseY, partialTick);
        runTheWrapper();
        if (cloth.isOpen() && turning != null) {
            // Torn: the cards come out now, into the inventory, as the wrapper comes off.
            tellTheServerItIsOpen();
            if (turning != null && !turning.finished()) {
                // One card at a time, which is what a pack is opened for.
                turning.tick();
                turning.draw(graphics, this.font, cardInHand(), mouseX, mouseY,
                        ClientSettings.reducedMotion());
            } else {
                // And then all of it at once, which is what you got.
                drawWhatWasInIt(graphics, mouseX, mouseY);
            }
        } else {
            drawThePack(graphics, mouseX, mouseY);
        }
        for (net.minecraft.client.gui.components.events.GuiEventListener child : children()) {
            if (child instanceof net.minecraft.client.gui.components.Renderable renderable) {
                renderable.render(graphics, mouseX, mouseY, partialTick);
            }
        }
    }

    /** When the wrapper came apart, so the cards can wait a moment before they come out. */
    private long openedAt;

    /** How long the torn pack is left standing there before the first card turns. */
    private static final long BEFORE_THE_CARDS = 900L;

    /** How far in front of the glow behind it a revealed card is drawn: more than a turned card leans back. */
    private static final float IN_FRONT_OF_ITS_GLOW = 60f;

    /**
     * Where the card being turned sits: where the wrapper was, at a card's shape rather than a pack's.
     * <p>The same place the pack was a moment ago, so the cards come out of it rather than appearing
     * somewhere else on the screen.
     */
    private Rect cardInHand() {
        int tall = Math.min(packHeight, height() - BELOW_THE_CARDS - 40);
        int wide = (int) Math.round(dev.gathering.core.ui.CardShape.widthFor(tall));
        return new Rect((width() - wide) / 2, Math.max(24, (height() - BELOW_THE_CARDS - tall) / 2),
                wide, tall);
    }

    /**
     * Runs the sheet forward, and notices the moment it comes apart.
     * <p>Here rather than in the drawing of the wrapper, because the drawing stops the instant the
     * wrapper opens - so the one frame that matters would be the one frame nothing asked about. And here
     * rather than in the drag, because a hand that lets go mid-tear still has the foil come apart under
     * its own weight a moment later, which no input handler ever sees.
     */
    private void runTheWrapper() {
        if (turning != null) {
            return;
        }
        long now = net.minecraft.Util.getMillis();
        float since = lastFrame == 0 ? 0f : (now - lastFrame) / 1000f;
        lastFrame = now;
        pull.advance(cloth, since);
        cloth.advance(since);
        soundedAt = PackSounds.tearing(soundedAt, cloth.torn());
        // Whether it is open, not whether it became open on this frame. The sheet can be run from
        // anywhere - a scripted hand does it outside the drawing entirely - so an edge that happened
        // between two frames is an edge nothing here ever saw, and the pack stayed shut for ever.
        if (cloth.isOpen()) {
            if (openedAt == 0L) {
                PackSounds.opened();
                openedAt = now;
            }
            // A moment with the top off before the first card. The owner asked for it: the tear is the
            // thing being done, and a card arriving on the same frame the strip comes away takes the end
            // of it away. The strip falls and the light from inside is all there is until then.
            if (now - openedAt < BEFORE_THE_CARDS) {
                return;
            }
            // Built once, when the cards come. Doing it every frame would re-sort a list whose order is
            // the whole point, as summaries arrive one packet at a time.
            turning = PackTurning.of(cards);
            revealed = turning.inOrder();
        }
    }

    /** The sealed pack, torn as far as it has been - which is wherever the hand has pulled it. */
    private void drawThePack(GuiGraphics graphics, int mouseX, int mouseY) {
        // Asked again at most a few times a second: a card whose details never arrive left this
        // building a list and an Optional per card on every frame for as long as the pack was up.
        long now = net.minecraft.Util.getMillis();
        if (!glowSettled && now - glowAskedAt >= GLOW_ASKED_EVERY) {
            glowAskedAt = now;
            settleGlow();
        }
        Matrix4f matrix = graphics.pose().last().pose();
        Rect where = new Rect(packX, packY, packWidth, packHeight);

        // The light out of the tear, under the foil, so what is coming through the hole is behind the
        // wrapper rather than painted over it.
        if (!cloth.isUntouched() && glow != PackGlow.NO_LIGHT) {
            // Brightest once the top is off, while the pack stands open and nothing else is happening:
            // this is the moment the light is for, and the owner could not find it at all.
            int alpha = Math.round(GLOW_ALPHA * Math.min(1f, 0.4f + cloth.torn())
                    * (cloth.isOpen() ? 1.6f : 1f));
            alpha = Math.min(255, alpha);
            // Hugging the seam rather than haloing a wide band: a glow spread a quarter of the pack's
            // width around a short rectangle puts most of itself off the left and right ends, which
            // reads as two smudges beside the pack rather than light coming out of it.
            GuiGlow.around(graphics, packX + packWidth / 8, packY + Math.round(packHeight * (float) CRIMP),
                    packWidth - packWidth / 4, Math.max(1, packHeight / 12),
                    Math.max(4, packHeight / 12), (alpha << 24) | (glow & 0x00FFFFFF));
        }

        PackClothRenderer.draw(matrix, cloth, PackFaceRenderer.WRAPPER, where);
        drawSymbol(matrix, where);

        // Only before it has been touched. Once somebody is pulling at it, the wrapper is the feedback;
        // a line of text cheering them on is the screen talking for the sake of it.
        if (cloth.isUntouched()) {
            graphics.drawCenteredString(this.font,
                    Component.translatable("screen.gathering.pack_take_hold"),
                    width() / 2, packY + packHeight + 8, 0xFFBFC7D2);
        }
    }

    /**
     * What was in it, laid out over the torn wrapper.
     * <p>The best card last, wherever it came out of the pack. Every ritual anybody has for
     * opening a booster is about arriving at that card rather than starting from it, and a
     * grid in collation order would hand it over in the middle of the second row.
     */
    private void drawWhatWasInIt(GuiGraphics graphics, int mouseX, int mouseY) {
        // Inset from the window rather than running to its edges: a row of cards touching
        // both sides reads as a screen that ran out of room, not as a pack laid out.
        int room = Math.min(width() - 2 * MARGIN_PIXELS, packWidth * 5);
        // As tall as the pack they came out of, and no taller. A ceiling is wanted - four
        // cards drawn to fill a window is silly - and that is the one worth having: the cards
        // come out the size of the wrapper that was holding them a second ago, so a small
        // pack reads as a handful rather than as four posters.
        int above = 18;
        PackLayout laid = PackLayout.fit(
                Math.max(1, revealed.size()), room, height() - above - BELOW_THE_CARDS, GAP, packHeight);
        int gridWidth = laid.width(GAP);
        int gridHeight = laid.height(GAP);
        int gridLeft = (width() - gridWidth) / 2;
        int gridTop = above + (height() - above - BELOW_THE_CARDS - gridHeight) / 2;
        long now = net.minecraft.Util.getMillis();
        this.grid = laid;
        this.gridLeft = gridLeft;
        this.gridTop = gridTop;
        if (leans.length != revealed.size()) {
            leans = new float[revealed.size()];
        }
        CardComponent over = null;
        for (int index = 0; index < revealed.size(); index++) {
            int column = index % laid.columns();
            int row = index / laid.columns();
            int x = gridLeft + column * (laid.cardWidth() + GAP);
            int y = gridTop + row * (laid.cardHeight() + GAP);
            CardComponent card = revealed.get(index);
            // Turned toward the cursor, most for the one nearest it. These are the cards
            // somebody has just been given: they are the point of the whole screen, and a
            // grid of them lying flat is a spreadsheet of what was in the pack rather than a
            // handful of cards. The one you are looking at leans toward you, and a foil
            // among them catches the light as it does.
            float toward = leanToward(mouseX, mouseY,
                    x + laid.cardWidth() / 2f, y + laid.cardHeight() / 2f, laid.cardWidth());
            if (index < leans.length) {
                leans[index] = toward;
            }
            float cardYaw = across(mouseX, x + laid.cardWidth() / 2f, laid.cardWidth())
                    * CARD_YAW * toward;
            float cardPitch = across(mouseY, y + laid.cardHeight() / 2f, laid.cardHeight())
                    * CARD_PITCH * toward;
            // Every rare and mythic lit from behind, and a special version - showcase, borderless,
            // extended art - in its own purple, pulsing slowly. Behind the card rather than a
            // border round it: a border is a frame drawn on the card, a glow is the card being
            // the one worth looking at. Steady for somebody who asked for less motion.
            int lit = RevealGlow.colorFor(ClientCardCache.get().summary(card).orElse(null));
            if (lit != 0) {
                float strength = RevealGlow.pulse(now, index, ClientSettings.reducedMotion());
                GuiGlow.around(graphics, x, y, laid.cardWidth(), laid.cardHeight(),
                        Math.max(4, laid.cardWidth() / 5),
                        (Math.round(0xD0 * strength) << 24) | (lit & 0x00FFFFFF));
            }
            // In front of its glow in depth, not only drawn after it: a card turned toward the cursor
            // leans its far edges back, and the glow, flat at the card's own depth, was drawn over them.
            graphics.pose().pushPose();
            graphics.pose().translate(0f, 0f, IN_FRONT_OF_ITS_GLOW);
            ClientCardCache.get().summary(card).ifPresentOrElse(
                    summary -> CardInspectPanel.renderArtTurned(
                            graphics, summary, card.flipped(),
                            x, y, laid.cardWidth(), laid.cardHeight(),
                            cardYaw, cardPitch, card.foil()),
                    () -> GatheringSprites.inset(
                            graphics, x, y, laid.cardWidth(), laid.cardHeight()));
            graphics.pose().popPose();
            // Held over a card, the read-a-card key shows it here exactly as it does over a
            // hand, a pile or a draft pack. A grid of cards you have just been given and
            // cannot look at properly is the one place in the mod that would not answer it.
            if (mouseX >= x && mouseX < x + laid.cardWidth()
                    && mouseY >= y && mouseY < y + laid.cardHeight()) {
                over = card;
            }
            // And one somebody has been chasing, marked in the corner. This is the moment a
            // wants list is for: a pack is a handful of names, and the one you have been
            // after for a month looks like all the others until something says so.
            if (card.scryfallId().filter(ClientWants::wants).isPresent()) {
                GatheringSprites.draw(graphics, Element.WANTED_MARK,
                        x + 2, y + 2, MARK_SIDE, MARK_SIDE);
            }
        }
        // The same stack while the cursor stays on the same card, rather than a new one every frame.
        if (over == null) {
            hoveredStack = net.minecraft.world.item.ItemStack.EMPTY;
            hoveredCard = null;
        } else if (!over.equals(hoveredCard)) {
            hoveredCard = over;
            hoveredStack = dev.gathering.item.CardItem.of(over);
        }
        ClientHoverState.setHovered(hoveredStack);

        graphics.drawCenteredString(this.font, this.title, width() / 2, gridTop - 14, 0xFFBFC7D2);
        int chased = howManyWereWanted();
        graphics.drawCenteredString(this.font,
                chased > 0
                        ? Component.translatable(
                                "screen.gathering.pack_kept_wanted", revealed.size(), chased)
                        : Component.translatable("screen.gathering.pack_kept", revealed.size()),
                width() / 2, gridTop + gridHeight + 6, chased > 0 ? WANTED : 0xFFBFC7D2);
    }

    /** How much of its turn each card took last frame. For the harness; see {@link #leanOf}. */
    private float[] leans = new float[0];

    /**
     * How far one of the pulled cards is turned toward the cursor, from nought to one.
     * <p>For the scripted run, which cannot photograph this: the cards it opens are made up
     * and have no art, so they take the placeholder path and nothing turns. What can be
     * checked is the arithmetic - the card under the cursor leans most, and one across the
     * grid from it barely at all - and that is the part of this that is new. The turning
     * itself is the inspect panel's, and has its own pictures.
     */
    float leanOf(int index) {
        return index >= 0 && index < leans.length ? leans[index] : 0f;
    }

    /** How big the mark on a card somebody was chasing is, in the corner of it. */
    private static final int MARK_SIDE = 5;

    /** The color of the wants list, so the line under the pack matches the marks above it. */
    private static final int WANTED = 0xFFFFD479;

    /** How many of these were on the wants list. */
    private int howManyWereWanted() {
        int chased = 0;
        for (CardComponent card : revealed) {
            if (card.scryfallId().filter(ClientWants::wants).isPresent()) {
                chased++;
            }
        }
        return chased;
    }

    /** How far a card in the grid turns toward the cursor. */
    private static final float CARD_YAW = 9f;
    private static final float CARD_PITCH = 5.5f;

    /**
     * How far away the cursor has to be before a card stops paying attention to it.
     * <p>In card widths. Without a falloff every card in the grid turns the same amount as
     * the one under the cursor, because a card three widths away is still to its left - which
     * came out as the whole grid leaning in one direction like a stack about to fall over.
     */
    private static final float NOTICES_WITHIN = 2.6f;

    /** How much of its turn a card this far from the cursor takes, from one down to nought. */
    private static float leanToward(int mouseX, int mouseY, float centerX, float centerY, int wide) {
        float span = Math.max(1f, wide * NOTICES_WITHIN);
        float away = (float) Math.hypot(mouseX - centerX, mouseY - centerY) / span;
        float left = Math.max(0f, 1f - away);
        // Squared, so the falloff is gentle near the cursor and quick further out - which is
        // what makes one card read as the one being looked at rather than four of them.
        return left * left;
    }

    /** Where a point sits across a card, minus one to one, clamped at its edges. */
    private static float across(int at, float center, int span) {
        return Math.max(-1f, Math.min(1f, (at - center) / Math.max(1f, span / 2f)));
    }

    /** How brightly the light comes out where it meets the paper. */
    private static final int GLOW_ALPHA = 190;

    /**
     * The set's symbol on the body of the wrapper, creasing and tearing with it.
     * <p>It was printed through the lens the whole pack used to be drawn with, and when the wrapper
     * became a sheet that lens went - taking the only call to this with it, silently, while the
     * comments went on describing a symbol nobody was drawing. On the cloth now, which is better
     * than where it was: it moves with the paper.
     */
    private void drawSymbol(Matrix4f matrix, Rect where) {
        // An archive pack prints the symbol of the set it is for, which it carries where a booster
        // carries its kind. One for no set in particular is plain paper: "archive" is not a set, and
        // asking for its symbol would spend a request on a URL that cannot exist.
        boolean archive = dev.gathering.item.PackComponent.ARCHIVE.equals(setCode);
        String printed = archive ? kind : setCode;
        if (printed == null || printed.isEmpty()) {
            return;
        }
        int color = PackWrapper.symbolColor(archive ? "" : kind);
        ClientSetSymbols.get().symbol(printed, color, 128).ifPresent(symbol ->
                PackClothRenderer.drawSymbol(matrix, cloth, symbol, where, SYMBOL_ACROSS, color));
    }

    /** How wide the symbol is printed, as a fraction of the wrapper. */
    private static final float SYMBOL_ACROSS = 0.42f;

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // The left button. Any button took hold, so a right-click tore a pack open.
        if (button != 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        if (turning != null && !turning.finished() && turning.grabbed(mouseX, mouseY, cardInHand())) {
            return true;
        }
        if (!cloth.isOpen() && cloth.grab(acrossSheet(mouseX), downSheet(mouseY), tallness())) {
            pull.stop();
            PackSounds.gripped();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        // Only while a card is actually held. This answered every drag while the stack was up, held or
        // not, so nothing underneath ever heard one.
        if (turning != null && !turning.finished() && turning.isDragging()) {
            turning.draggedTo(dragX, cardInHand());
            return true;
        }
        if (cloth.isHeld()) {
            cloth.dragTo(acrossSheet(mouseX), downSheet(mouseY));
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (turning != null && !turning.finished() && turning.isDragging()) {
            turning.letGo(cardInHand());
            return true;
        }
        if (cloth.isHeld()) {
            // Let go and it falls or springs back, depending on what is left holding it.
            cloth.letGo();
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    /** The pack's height over its width, which is what makes a reach on the sheet a circle on the screen. */
    private float tallness() {
        return packHeight / (float) Math.max(1, packWidth);
    }

    /**
     * The keyboard's way into the pack and through the stack, for anybody not dragging with a mouse.
     * <p>A ceremony only a mouse can perform is a ceremony some players cannot have. Space or Enter tears
     * the wrapper, by pulling it the way a hand does - unless Done is what the keyboard is on, which is
     * somebody asking to leave.
     */
    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (turning != null && !turning.finished() && isTurnKey(key)) {
            turning.turn();
            return true;
        }
        if (!cloth.isOpen() && isTearKey(key) && getFocused() != doneButton) {
            if (!pull.isPulling() && pull.begin(cloth, tallness())) {
                PackSounds.gripped();
            }
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    private static boolean isTearKey(int key) {
        return key == org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE || key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;
    }

    /**
     * Nothing, rather than Done.
     * <p>Done is the only widget here, so a player on the keyboard arrived with it chosen, and the first
     * press closed the pack without opening it on screen. Tab still reaches it.
     */
    @Override
    protected void setInitialFocus() {
    }

    private static boolean isTurnKey(int key) {
        return key == org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE
                || key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER
                || key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT
                || key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT;
    }

    /** How far along the tear was when it last made a noise. */
    private float soundedAt;

    /**
     * Where the hand is, in the sheet's own space.
     * <p>The solver works in nought to one across the wrapper and down it, whatever size the window is,
     * so this is the one place the two meet.
     */
    private float acrossSheet(double mouseX) {
        return (float) ((mouseX - packX) / Math.max(1, packWidth));
    }

    private float downSheet(double mouseY) {
        return (float) ((mouseY - packY) / Math.max(1, packHeight));
    }

    /**
     * Where the pack is on screen, so the scripted run can aim a real cursor at it.
     * <p>Given rather than a "tear it for me" hook on purpose: what is worth checking is that
     * dragging across the wrapper tears it, and a shortcut past the mouse would check that
     * the tear works and not that anything reaches it.
     */
    public int packLeft() {
        return packX;
    }

    public int packWidth() {
        return packWidth;
    }

    public int packTop() {
        return packY;
    }

    public int packHeight() {
        return packHeight;
    }

    public int packMiddleY() {
        return packY + packHeight / 2;
    }

    /** How many cards have been turned, or -1 where the pack is not being turned at all. For the tour. */
    public int turnedSoFar() {
        return turning == null ? -1 : turning.shown();
    }

    /** Whether every card has been turned and the spread is showing. For the tour. */
    public boolean turnedThrough() {
        return turning == null || turning.finished();
    }

    /** Whether the card in front is lit by something worth announcing behind it. For the tour. */
    public boolean promisesSomething() {
        return turning != null && turning.nextUp().worthAnnouncing();
    }

    /** The wrapper itself, for the scripted run. */
    public dev.gathering.core.ui.PackCloth cloth() {
        return cloth;
    }

    /** What came out, in the order it is being shown. Empty until the wrapper is off. */
    public List<CardComponent> shown() {
        return revealed;
    }

    /**
     * The middle of one revealed card, as it was last drawn, or null before it has been.
     * <p>For the scripted run, which points a real cursor at a real card to find out whether
     * the read-a-card key answers over one.
     */
    public int[] middleOfCard(int index) {
        if (grid == null || index < 0 || index >= revealed.size()) {
            return null;
        }
        int column = index % grid.columns();
        int row = index / grid.columns();
        return new int[] {
                gridLeft + column * (grid.cardWidth() + GAP) + grid.cardWidth() / 2,
                gridTop + row * (grid.cardHeight() + GAP) + grid.cardHeight() / 2};
    }

    public int glow() {
        return glow;
    }

    /** Where the revealed cards were last drawn, together, or an empty rectangle before they were. */
    dev.gathering.core.ui.Rect cardsDrawn() {
        return grid == null ? dev.gathering.core.ui.Rect.NONE
                : new dev.gathering.core.ui.Rect(gridLeft, gridTop, grid.width(GAP), grid.height(GAP));
    }

    /** Where Done is. */
    dev.gathering.core.ui.Rect done() {
        return doneButton == null ? dev.gathering.core.ui.Rect.NONE
                : new dev.gathering.core.ui.Rect(doneButton.getX(), doneButton.getY(), doneButton.getWidth(), doneButton.getHeight());
    }

    /** The token the cards wait under, or blank. */
    private final String wrapper;

    /**
     * Where closing goes: the screen that was up when the pack arrived, or null for none.
     * <p>A pack is opened by hand from the world, and its cards can take a while to come - the set is
     * read the first time anybody opens one, which can be half a minute. In that time a player sits down
     * at a table, opens a chest, starts typing, and the pack used to arrive over whatever they had opened
     * and close to nothing: the board's camera let go of the table, and a chest's screen was replaced
     * without its menu being closed on either side. So it comes back to what it covered, as every detour
     * in this mod does.
     */
    private final Screen back;

    /** The next pack, when another arrived while this one was up: shown once this one is closed. */
    private PackOpeningScreen next;

    /** Whether this is closing to the pack after it, which leaves that pack waiting to be torn. */
    private boolean handingOn;

    /**
     * Shows this pack once the ones before it are closed.
     * <p>A second pack arriving used to take this one's place, which tore this one unseen: its cards went
     * into the inventory and nobody saw what came out of it. Each pack is opened in its turn now.
     */
    void thenShow(PackOpeningScreen later) {
        PackOpeningScreen last = this;
        while (last.next != null) {
            last = last.next;
        }
        last.next = later;
    }

    /** The screen this goes back to, or null. */
    Screen back() {
        return back;
    }

    /** The pack waiting behind this one, or null. For the scripted harness. */
    PackOpeningScreen next() {
        return next;
    }

    /** Which set's pack this is. For the scripted harness. */
    String setCode() {
        return setCode;
    }

    @Override
    public void onClose() {
        ClientHoverState.clear();
        if (next != null) {
            handingOn = true;
            this.minecraft.setScreen(next);
        } else {
            this.minecraft.setScreen(back);
        }
    }

    /** Whether the server has been told this pack is open. Once is all it takes, and all it tears. */
    private boolean told;

    /**
     * Tells the server the wrapper is off, so the cards waiting under it are handed over. On the tear
     * finishing, or on the screen closing first: leaving a pack unopened on the screen is still having
     * opened it.
     */
    private void tellTheServerItIsOpen() {
        if (told || wrapper.isEmpty()) {
            return;
        }
        told = true;
        ClientNetworking.send(new dev.gathering.network.PackTornPayload(wrapper));
    }

    @Override
    public void removed() {
        tellTheServerItIsOpen();
        if (!handingOn) {
            // Put away by something other than the pack after it - a death screen, a screen the server
            // opened - so the packs waiting behind this one will not be shown. Their cards come now, as
            // a closed pack's do, rather than after the server's minute and a half.
            for (PackOpeningScreen waiting = next; waiting != null; waiting = waiting.next) {
                waiting.tellTheServerItIsOpen();
            }
        }
        // The grid is gone, so nothing is under the cursor any more. Left set, the read-a-card
        // key would keep showing the last card of a pack that is no longer on screen.
        ClientHoverState.clear();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
