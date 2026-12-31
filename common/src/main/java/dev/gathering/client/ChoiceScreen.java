package dev.gathering.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.gathering.core.ui.ChoiceLayout;
import dev.gathering.core.ui.ListScroll;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/**
 * "Which one?"
 * <p>A handful of named answers, each a button. For the questions where the answers are known
 * and few - which basic land, and whatever else turns out to be shaped like that - because
 * typing "Plains" into a box is three seconds and a spelling mistake where pressing Plains is
 * neither.
 * <p>Deliberately not a text field with suggestions. The whole value of a question with six
 * answers is that it cannot be answered wrongly, and a box you can type anything into throws
 * that away to save a screen.
 * <p>A long one scrolls - everything under one point of a crowded board is as many answers as there
 * are cards - with the way out always on screen. See {@link ChoiceLayout}.
 * <p>Client-only.
 */
public final class ChoiceScreen extends ChildScreen {

    private static final int LABEL = 0xFFE8E4DC;

    /** One answer: what it is called, and what happens when it is pressed. */
    public record Option(Component label, Runnable chosen) {
    }

    private final Component question;
    private final List<Option> options;
    private final FocusKeeper focus = new FocusKeeper();

    private ChoiceLayout layout = ChoiceLayout.of(1, 1, 0, 1);

    /** The first row of answers showing, where there are more than the window has room for. */
    private int scroll;

    public ChoiceScreen(Component question, List<Option> options, Screen back) {
        super(question, back);
        this.question = question;
        this.options = List.copyOf(options);
    }

    @Override
    protected void init() {
        layout = ChoiceLayout.of(this.width, this.height, options.size(), ChoiceLayout.acrossFor(
                options.stream().mapToInt(option -> this.font.width(option.label())).toArray()));
        scroll = ListScroll.within(scroll, layout.rows(), layout.rowsShown());
        int first = scroll * layout.across();
        for (int index = first; index < Math.min(options.size(), first + layout.answersShown()); index++) {
            Option option = options.get(index);
            addRenderableWidget(focus.named("answer:" + index, GatheringButtons.of(
                    layout.answerAt(index - first), option.label(), () -> choose(option))));
        }

        // A way out that is not the escape key, for the same reason every other panel here
        // has one: a screen you can only leave by a key nobody told you about is a screen
        // that has trapped you.
        addRenderableWidget(focus.named("cancel", GatheringButtons.of(layout.cancel(),
                Component.translatable("gui.cancel"), this::onClose)));
    }

    private void choose(Option option) {
        this.onClose();
        option.chosen().run();
    }

    private boolean scrollTo(int wanted) {
        int now = ListScroll.within(wanted, layout.rows(), layout.rowsShown());
        if (now == scroll) {
            return false;
        }
        scroll = now;
        focus.rebuild(this, this::rebuildWidgets, () -> "cancel");
        return true;
    }

    /** The wheel moves the answers wherever it is turned: this panel has one thing to scroll. */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!ListScroll.scrolls(layout.rows(), layout.rowsShown())) {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        scrollTo(ListScroll.after(scroll, layout.rows(), layout.rowsShown(), scrollY));
        return true;
    }

    /** And the page keys, or the answers out of sight could only be reached with a mouse. */
    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        int way = key == InputConstants.KEY_PAGEDOWN ? 1 : key == InputConstants.KEY_PAGEUP ? -1 : 0;
        if (way != 0 && scrollTo(scroll + way * layout.rowsShown())) {
            return true;
        }
        return super.keyPressed(event);
    }

    /** The panel goes behind the buttons, not over them. */
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        Prompts.panel(graphics, layout.panel());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        Prompts.question(graphics, this.font, question, layout.panel(), ChoiceLayout.margin(), LABEL);
        ListScrollbar.draw(graphics, layout.scrollbar(), scroll, layout.rowsShown(), layout.rows());
    }
}
