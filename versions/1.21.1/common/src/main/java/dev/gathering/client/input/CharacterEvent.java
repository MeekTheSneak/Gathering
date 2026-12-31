package dev.gathering.client.input;

/** A character typed, as newer Minecraft says it. */
public record CharacterEvent(int codepoint) {

    public String codepointAsString() {
        return Character.toString(codepoint);
    }
}
