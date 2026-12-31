package dev.gathering.client;

import dev.gathering.core.ui.Rect;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/**
 * "What is it called?"
 * <p>One field and a button. The same shape as {@link AmountScreen} and for the same reason:
 * the alternative to asking is a menu of the five answers somebody thought of, and the sixth
 * thing anybody tries is not on it.
 * <p>Answers nothing when the field is empty, so a stray press does not send a lookup for the
 * empty string.
 * <p>Client-only.
 */
public final class TextPromptScreen extends ChildScreen {

    private static final int LABEL = 0xFFE8E4DC;
    private static final int DIM = 0xFF9A9690;

    private static final int PANEL_WIDTH = 230;
    private static final int MARGIN = 10;
    private static final int ROW = 18;
    private static final int GAP = 6;

    private final Component question;
    private final Component hint;
    private final int maxLength;
    private final Consumer<String> answer;

    private Rect panel = Rect.NONE;
    private EditBox field;
    private int hintTop;

    public TextPromptScreen(Component question, Component hint, int maxLength,
            Consumer<String> answer, Screen back) {
        super(question, back);
        this.question = question;
        this.hint = hint;
        this.maxLength = maxLength;
        this.answer = answer;
    }

    @Override
    protected void init() {
        int height = MARGIN * 2 + ROW * 3 + GAP * 2 + this.font.lineHeight + 3;
        panel = new Rect(
                (this.width - PANEL_WIDTH) / 2,
                Math.max(MARGIN, (this.height - height) / 2),
                PANEL_WIDTH,
                Math.min(height, this.height - MARGIN * 2));

        int top = panel.y() + MARGIN + ROW;
        // What was being typed, for a window resized halfway through the answer.
        String typed = field == null ? "" : field.getValue();
        field = new EditBox(this.font, panel.x() + MARGIN, top,
                panel.width() - MARGIN * 2, ROW, question);
        field.setMaxLength(maxLength);
        field.setValue(typed);
        addRenderableWidget(field);
        setInitialFocus(field);

        // Ok commits, so canceling needed a button of its own rather than a key the player
        // has to already know about.
        // Under the examples, which are under the field they are examples for. They used to
        // sit below the buttons, where a line explaining what to type is read after the
        // button that sends it - and a second time in the field itself as a placeholder,
        // which is one line of help written twice and shown in neither place reliably.
        hintTop = top + ROW + 3;
        int decideTop = hintTop + this.font.lineHeight + GAP;
        int half = (panel.width() - MARGIN * 2 - GAP) / 2;
        addRenderableWidget(GatheringButtons.of(
                panel.x() + MARGIN, decideTop, half, ROW,
                Component.translatable("gui.cancel"), this::onClose));
        addRenderableWidget(GatheringButtons.of(
                panel.right() - MARGIN - half, decideTop, half, ROW,
                Component.translatable("gui.ok"), this::confirm));
    }

    private void confirm() {
        String typed = field.getValue().trim();
        this.onClose();
        if (!typed.isEmpty()) {
            answer.accept(typed);
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (Prompts.confirms(key)) {
            confirm();
            return true;
        }
        return super.keyPressed(event);
    }

    /** Behind the widgets. Drawn after them, the panel covers every button on the screen. */
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        Prompts.panel(graphics, panel);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        Prompts.question(graphics, this.font, question, panel, MARGIN, LABEL);
        Prompts.hint(graphics, this.font, hint, panel, hintTop, MARGIN, DIM);
    }

}
