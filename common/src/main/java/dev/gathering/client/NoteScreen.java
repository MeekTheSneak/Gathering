package dev.gathering.client;

import dev.gathering.core.game.CardNote;
import dev.gathering.core.game.CardStrength;
import dev.gathering.core.ui.Rect;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/**
 * The pen.
 * <p>What a real table does with a scrap of paper and a biro: "flying until end of turn",
 * "this is the morph", "goes back to their side at upkeep". The mod has no rules engine and
 * never will, so the way a group remembers a rule is by writing it on the card - and until
 * this existed the only way to do that was to say it out loud and hope.
 * <p>One line, typed and confirmed with a key, because writing a note is a thing done in the
 * middle of somebody else's turn and it should take about as long as saying it would.
 * <p>Client-only.
 */
public final class NoteScreen extends ChildScreen {

    private static final int LABEL = 0xFFE8E4DC;
    private static final int HINT = 0xFF8E8A82;

    private static final int PANEL_WIDTH = 230;
    private static final int MARGIN = 10;
    private static final int ROW = 18;
    private static final int GAP = 4;

    /**
     * Which pen this is: how much fits, what the strings are called, and what counts as
     * unchanged.
     * <p>Two things are written on a card - a reminder across it, and a power and toughness
     * in the corner - and they are the same screen because they are the same act. What
     * differs between them is only the length and the words, so that is all this carries.
     */
    public record Pen(
            int longest,
            String rubOut,
            String hint,
            java.util.function.BiPredicate<String, String> unchanged) {

        /** A reminder written across the card. */
        public static final Pen NOTE = new Pen(CardNote.LONGEST,
                "screen.gathering.note.rub_out", "screen.gathering.note.hint", CardNote::same);

        /** A power and toughness written over the printed ones. */
        public static final Pen STRENGTH = new Pen(CardStrength.LONGEST,
                "screen.gathering.strength.rub_out", "screen.gathering.strength.hint",
                CardStrength::same);
    }

    private final Component question;
    private final String before;
    private final Consumer<String> answer;
    private final Pen pen;

    private Rect panel = Rect.NONE;
    private EditBox note;

    public NoteScreen(Component question, String before, Consumer<String> answer, Screen back) {
        this(Pen.NOTE, question, before, answer, back);
    }

    public NoteScreen(
            Pen pen, Component question, String before, Consumer<String> answer, Screen back) {
        super(question, back);
        this.pen = pen;
        this.question = question;
        this.before = before == null ? "" : before;
        this.answer = answer;
    }

    @Override
    protected void init() {
        int height = MARGIN * 2 + ROW * 3 + GAP * 3;
        panel = new Rect(
                (this.width - PANEL_WIDTH) / 2,
                Math.max(MARGIN, (this.height - height) / 2),
                PANEL_WIDTH,
                Math.min(height, this.height - MARGIN * 2));

        int top = panel.y() + MARGIN + ROW;
        // What was being typed, for a window resized halfway through; what is on the card, to begin with.
        String typed = note == null ? before : note.getValue();
        note = new EditBox(this.font, panel.x() + MARGIN, top,
                panel.width() - MARGIN * 2, ROW, question);
        // The room before the words. A box starts out holding thirty-two characters and cuts what it is
        // given to that, so a longer note came back with its end gone - and pressing Ok to leave it as it
        // was wrote the short one onto the card.
        note.setMaxLength(pen.longest());
        note.setValue(typed);
        addRenderableWidget(note);
        setInitialFocus(note);

        // Three, not two. Rubbing a note out is the other half of writing one, and a player
        // who had to select the whole line and delete it to do that would find the pen
        // easier to pick up than to put down.
        int decideTop = top + ROW + GAP * 2;
        int third = (panel.width() - MARGIN * 2 - GAP * 2) / 3;
        addRenderableWidget(GatheringButtons.of(
                panel.x() + MARGIN, decideTop, third, ROW,
                Component.translatable("gui.cancel"), this::onClose));
        addRenderableWidget(GatheringButtons.of(
                panel.x() + MARGIN + third + GAP, decideTop, third, ROW,
                Component.translatable(pen.rubOut()), () -> confirm("")));
        addRenderableWidget(GatheringButtons.of(
                panel.right() - MARGIN - third, decideTop, third, ROW,
                Component.translatable("gui.ok"), this::confirmTyped));
    }

    private void confirmTyped() {
        confirm(note.getValue());
    }

    /**
     * Sends it and gets out of the way.
     * <p>Nothing is sent when the note has not changed. A note rewritten as itself would put
     * a line in the log saying somebody wrote on a card and leave undo a step to walk back
     * through, for a card that looks exactly as it did.
     */
    private void confirm(String written) {
        this.onClose();
        if (!pen.unchanged().test(written, before)) {
            answer.accept(written);
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (Prompts.confirms(key)) {
            confirmTyped();
            return true;
        }
        return super.keyPressed(event);
    }

    /** The panel goes behind the widgets, not over them. */
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        Prompts.panel(graphics, panel);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        Prompts.question(graphics, this.font, question, panel, MARGIN, LABEL);
        Prompts.hint(graphics, this.font, Component.translatable(pen.hint()), panel,
                panel.bottom() - MARGIN + 1, MARGIN, HINT);
    }
}
