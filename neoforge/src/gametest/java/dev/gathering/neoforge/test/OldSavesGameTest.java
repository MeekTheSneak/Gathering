package dev.gathering.neoforge.test;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.gathering.item.CardItem;
import dev.gathering.server.SavedTags;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;

/**
 * Items this mod wrote into its own files under an older version of the game.
 * <p>The game brings its own saves up to date and knows nothing of these: a prize waiting to be won, or
 * an item owed to somebody who was away, is written by the mod, and what the game calls an enchantment
 * or a name in 26.3 is not what it called one in 1.21.1. Read as they stand, an enchanted prize is
 * nothing at all, and the player it was promised to gets nothing.
 */
public final class OldSavesGameTest {

    /** A pickaxe put up as a prize on 1.21.1, letter for letter as it was saved there. */
    private static final String PRIZE = """
            {id: "minecraft:diamond_pickaxe", count: 1, components: {
                "minecraft:custom_name": '"Round Winner"',
                "minecraft:enchantments": {levels: {"minecraft:fortune": 3}}}}""";

    /** A card owed to somebody, the same way: the mod's own part of it has not changed. */
    private static final String CARD = """
            {id: "gathering:card", count: 2, components: {
                "gathering:card": {scryfall_id: "aaaaaaaa-1111-4111-8111-111111111111", foil: 1b}}}""";

    /** What was enchanted and named on 1.21.1 still is. */
    @GameTest(template = "empty")
    public static void aPrizeFromAnOlderVersionIsStillThePrize(GameTestHelper helper) {
        ItemStack prize = read(helper, PRIZE);
        if (!prize.is(Items.DIAMOND_PICKAXE)) {
            helper.fail("A prize saved on 1.21.1 read back as " + prize);
            return;
        }
        var fortune = helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.FORTUNE);
        int level = prize.getEnchantments().getLevel(fortune);
        if (level != 3) {
            helper.fail("A prize saved with Fortune III read back with Fortune " + level);
        }
        String name = prize.getHoverName().getString();
        if (!name.equals("Round Winner") || !prize.has(DataComponents.CUSTOM_NAME)) {
            helper.fail("A prize named Round Winner read back named " + name);
        }
        helper.succeed();
    }

    /** And a card is the card it was, foil and all. */
    @GameTest(template = "empty")
    public static void aCardFromAnOlderVersionIsStillTheCard(GameTestHelper helper) {
        ItemStack card = read(helper, CARD);
        var component = CardItem.cardOf(card).orElse(null);
        if (component == null || card.getCount() != 2 || !component.foil()
                || !component.scryfallId().equals(java.util.Optional.of(
                        UUID.fromString("aaaaaaaa-1111-4111-8111-111111111111")))) {
            helper.fail("Two foils saved on 1.21.1 read back as " + card + " carrying " + component);
        }
        helper.succeed();
    }

    /** What is written now is read back now, and says which version wrote it for whatever reads it next. */
    @GameTest(template = "empty")
    public static void whatIsWrittenNowReadsBackNow(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        ItemStack before = read(helper, PRIZE);
        CompoundTag saved = SavedTags.stack(before, registries);
        ItemStack after = SavedTags.readStack(registries, saved).orElse(ItemStack.EMPTY);
        if (!ItemStack.matches(before, after)) {
            helper.fail("Saved " + before + " as " + saved + " and read back " + after);
        }
        helper.succeed();
    }

    private static ItemStack read(GameTestHelper helper, String saved) {
        try {
            return SavedTags.readStack(helper.getLevel().registryAccess(), TagParser.parseCompoundFully(saved))
                    .orElse(ItemStack.EMPTY);
        } catch (CommandSyntaxException misspelled) {
            throw new IllegalStateException(misspelled);
        }
    }
}
