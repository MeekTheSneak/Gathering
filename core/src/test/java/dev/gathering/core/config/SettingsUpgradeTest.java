package dev.gathering.core.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SettingsUpgradeTest {

    private static final String OLD_FILE = """
            # A settings file from before the coin.

            [collection]
            sealed_price_item = "minecraft:emerald"
            sealed_price_block = "minecraft:emerald_block"
            sealed_price_block_worth = 9
            village_shop_weight = 8
            """;

    @Test
    @DisplayName("a file from before a default changed is brought up to date")
    void oldDefaultsMove() {
        assertThat(SettingsUpgrade.versionOf(OLD_FILE)).isEqualTo(1);

        SettingsUpgrade.Upgraded upgraded = SettingsUpgrade.upgrade(OLD_FILE, 1);

        assertThat(SettingsUpgrade.valueOf(upgraded.text(), "collection.sealed_price_item"))
                .isEqualTo("\"gathering:mana_coin\"");
        assertThat(SettingsUpgrade.valueOf(upgraded.text(), "collection.village_shop_weight")).isEqualTo("60");
        // Four that were at their first default, and the shop's weight a second time: it has moved twice.
        assertThat(upgraded.changed()).hasSize(5);
        assertThat(upgraded.changed()).anyMatch(said -> said.startsWith("collection.sealed_price_item"));
        assertThat(SettingsUpgrade.versionOf(upgraded.text())).isEqualTo(SettingsUpgrade.VERSION);
    }

    @Test
    @DisplayName("a file from the version before has only what changed since")
    void onlyWhatChangedSince() {
        String versionTwo = """
                [collection]
                sealed_price_item = "minecraft:emerald"
                village_shop_weight = 20

                [settings]
                version = 2
                """;
        SettingsUpgrade.Upgraded upgraded = SettingsUpgrade.upgrade(versionTwo, SettingsUpgrade.versionOf(versionTwo));

        assertThat(upgraded.changed()).containsExactly("collection.village_shop_weight 20 -> 60");
        // Emeralds in a file of this version are somebody's choice: it was coins by default already.
        assertThat(SettingsUpgrade.valueOf(upgraded.text(), "collection.sealed_price_item"))
                .isEqualTo("\"minecraft:emerald\"");
    }

    @Test
    @DisplayName("an old default with a comment after it is still an old default")
    void aCommentDoesNotHideAnOldDefault() {
        String noted = OLD_FILE.replace("sealed_price_item = \"minecraft:emerald\"",
                "sealed_price_item = \"minecraft:emerald\" # what the shop takes");

        SettingsUpgrade.Upgraded upgraded = SettingsUpgrade.upgrade(noted, 1);

        assertThat(SettingsUpgrade.valueOf(upgraded.text(), "collection.sealed_price_item"))
                .startsWith("\"gathering:mana_coin\"");
    }

    @Test
    @DisplayName("a value somebody chose is left exactly as they wrote it")
    void chosenValuesStay() {
        String chosen = OLD_FILE.replace("village_shop_weight = 8", "village_shop_weight = 3")
                .replace("sealed_price_item = \"minecraft:emerald\"", "sealed_price_item = \"minecraft:diamond\"");

        SettingsUpgrade.Upgraded upgraded = SettingsUpgrade.upgrade(chosen, 1);

        assertThat(SettingsUpgrade.valueOf(upgraded.text(), "collection.village_shop_weight")).isEqualTo("3");
        assertThat(SettingsUpgrade.valueOf(upgraded.text(), "collection.sealed_price_item"))
                .isEqualTo("\"minecraft:diamond\"");
        assertThat(upgraded.changed()).noneMatch(said -> said.startsWith("collection.village_shop_weight"));
    }

    @Test
    @DisplayName("a file already at this version is not touched")
    void currentFilesAreLeftAlone() {
        String current = SettingsUpgrade.upgrade(OLD_FILE, 1).text();

        assertThat(SettingsUpgrade.versionOf(current)).isEqualTo(SettingsUpgrade.VERSION);
        assertThat(SettingsUpgrade.upgrade(current, SettingsUpgrade.VERSION).changed()).isEmpty();
    }

    @Test
    @DisplayName("a comment beside the version, or beside its heading, does not hide it")
    void commentsDoNotHideTheVersion() throws Exception {
        String current = SettingsUpgrade.upgrade(OLD_FILE, 1).text();
        int line = current.indexOf("version = ");
        int end = current.indexOf('\n', line) < 0 ? current.length() : current.indexOf('\n', line);
        String noted = (current.substring(0, end) + " # leave this alone" + current.substring(end))
                .replace("[settings]", "[settings] # not mine")
                .replace("[collection]", "[collection] # the shop");

        assertThat(SettingsUpgrade.versionOf(noted)).isEqualTo(SettingsUpgrade.VERSION);
        // And stamping it again does not write a second one, which the reader would refuse.
        assertThat(Toml.read(SettingsUpgrade.upgrade(noted, 1).text())).isNotNull();
    }

    @Test
    @DisplayName("the file this version writes says it is this version")
    void theShippedFileSaysSo() {
        assertThat(SettingsUpgrade.versionOf(GatheringConfig.defaultFileText()))
                .isEqualTo(SettingsUpgrade.VERSION);
    }
}
