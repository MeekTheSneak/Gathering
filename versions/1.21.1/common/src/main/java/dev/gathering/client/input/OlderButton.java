package dev.gathering.client.input;

import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * A button told what was pressed in one piece, as newer versions tell it: {@link OlderScreen}, for a button.
 * <p>Client-only.
 */
public class OlderButton extends Button {

    protected OlderButton(int x, int y, int width, int height, Component message, OnPress onPress,
            CreateNarration narration) {
        super(x, y, width, height, message, onPress, narration);
    }

    @Override
    public final boolean mouseClicked(double mouseX, double mouseY, int button) {
        return mouseClicked(new MouseButtonEvent(mouseX, mouseY, button), false);
    }

    /** @param doubled never said by 1.21.1, which does not tell a button */
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        return super.mouseClicked(event.x(), event.y(), event.button());
    }

    @Override
    public final boolean mouseReleased(double mouseX, double mouseY, int button) {
        return mouseReleased(new MouseButtonEvent(mouseX, mouseY, button));
    }

    public boolean mouseReleased(MouseButtonEvent event) {
        return super.mouseReleased(event.x(), event.y(), event.button());
    }

    @Override
    public final void onPress() {
        onPress(new InputWithModifiers() {
        });
    }

    public void onPress(InputWithModifiers input) {
        super.onPress();
    }
}
