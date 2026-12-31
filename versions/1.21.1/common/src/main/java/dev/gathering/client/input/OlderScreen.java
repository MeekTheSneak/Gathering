package dev.gathering.client.input;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * A screen told what was pressed in one piece, as newer versions tell it.
 * <p>1.21.1 hands a screen the numbers one by one. Every screen of the mod's is one of these there: the game's own
 * methods are answered here, once, by the ones the screens are written with, and those go back to the game where a
 * screen has nothing to say.
 * <p>Client-only.
 */
public abstract class OlderScreen extends Screen {

    protected OlderScreen(Component title) {
        super(title);
    }

    @Override
    public final boolean mouseClicked(double mouseX, double mouseY, int button) {
        return mouseClicked(new MouseButtonEvent(mouseX, mouseY, button), false);
    }

    /** @param doubled never said by 1.21.1, which does not tell a screen */
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        return super.mouseClicked(event.x(), event.y(), event.button());
    }

    @Override
    public final boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return mouseDragged(new MouseButtonEvent(mouseX, mouseY, button), dragX, dragY);
    }

    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        return super.mouseDragged(event.x(), event.y(), event.button(), dragX, dragY);
    }

    @Override
    public final boolean mouseReleased(double mouseX, double mouseY, int button) {
        return mouseReleased(new MouseButtonEvent(mouseX, mouseY, button));
    }

    public boolean mouseReleased(MouseButtonEvent event) {
        return super.mouseReleased(event.x(), event.y(), event.button());
    }

    @Override
    public final boolean keyPressed(int key, int scancode, int modifiers) {
        return keyPressed(new KeyEvent(key, scancode, modifiers));
    }

    public boolean keyPressed(KeyEvent event) {
        return super.keyPressed(event.key(), event.scancode(), event.modifiers());
    }

    @Override
    public final boolean charTyped(char letter, int modifiers) {
        return charTyped(new CharacterEvent(letter));
    }

    public boolean charTyped(CharacterEvent event) {
        // Half of a letter too large for one char is a letter of its own here: that is how 1.21.1 sends it.
        return super.charTyped((char) event.codepoint(), 0);
    }
}
