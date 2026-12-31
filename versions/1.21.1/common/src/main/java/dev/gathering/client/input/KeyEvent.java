package dev.gathering.client.input;

/** A key pressed, as newer Minecraft says it. */
public record KeyEvent(int key, int scancode, int modifiers) implements InputWithModifiers {

    /** Enter, on the main keys or the number pad, or the space bar: what presses a button. */
    public boolean isSelection() {
        return key == 257 || key == 335 || key == 32;
    }
}
