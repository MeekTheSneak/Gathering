package dev.gathering.core.decklist;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** A deck copied out of the mod is a deck that can be pasted back in. */
class DecklistWriterTest {

    @Test
    @DisplayName("copies are counted, sections are headed, and an empty one is not mentioned")
    void reads() {
        assertThat(DecklistWriter.write(List.of("Lathril, Blade of the Elves"),
                List.of("Forest", "Llanowar Elves", "Forest"), List.of()))
                .isEqualTo("""
                        Commander
                        1 Lathril, Blade of the Elves

                        Deck
                        2 Forest
                        1 Llanowar Elves
                        """);
        assertThat(DecklistWriter.write(List.of(), List.of(), List.of())).isEmpty();
    }

    @Test
    @DisplayName("what it writes is what the importer reads")
    void comesBackTheSame() {
        String written = DecklistWriter.write(List.of("Atraxa, Praetors' Voice"),
                List.of("Fire // Ice", "Sol Ring", "Sol Ring"), List.of("+2 Mace"));

        ParsedDecklist read = DecklistParser.parse(written);

        assertThat(read.entries()).extracting(DecklistEntry::section, DecklistEntry::quantity, DecklistEntry::name)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(DeckSection.COMMANDER, 1, "Atraxa, Praetors' Voice"),
                        org.assertj.core.groups.Tuple.tuple(DeckSection.MAINBOARD, 1, "Fire // Ice"),
                        org.assertj.core.groups.Tuple.tuple(DeckSection.MAINBOARD, 2, "Sol Ring"),
                        org.assertj.core.groups.Tuple.tuple(DeckSection.SIDEBOARD, 1, "+2 Mace"));
    }
}
