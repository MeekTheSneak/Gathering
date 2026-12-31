package dev.gathering.client.input;

import net.minecraft.client.gui.screens.Screen;

/** A key or a mouse button with what was held down along with it, as newer versions hand one to a screen. */
public interface InputWithModifiers {

    default boolean hasShiftDown() {
        return Screen.hasShiftDown();
    }
}
