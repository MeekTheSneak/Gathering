package dev.gathering.client.input;

/** A click, as newer Minecraft says it: where, and with which button. */
public record MouseButtonEvent(double x, double y, int button) implements InputWithModifiers {
}
