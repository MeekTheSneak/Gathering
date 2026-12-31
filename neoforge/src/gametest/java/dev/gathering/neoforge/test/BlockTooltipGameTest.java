package dev.gathering.neoforge.test;

import dev.gathering.Gathering;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * A block says nothing in the hand, and the things that carry information still do.
 * <p>This test used to assert the opposite: that every block explained itself. The owner's call
 * (2026-09-18) is that it was too much - a line under a chair, a shop counter, a table and a coin
 * is a line under everything, and a tooltip under everything is a tooltip nobody reads under the
 * two that actually carry something. A card, a deck and a sealed product say what they hold,
 * because that cannot be seen any other way; a block is learned by placing it.
 */
public final class BlockTooltipGameTest {

    private BlockTooltipGameTest() {
    }

    @GameTest(template = "empty")
    public static void ablockSaysNothingInTheHand(GameTestHelper helper) {
        List<String> talkative = new ArrayList<>();
        int blocks = 0;
        for (Item item : BuiltInRegistries.ITEM) {
            if (!(item instanceof BlockItem)
                    || !Gathering.MOD_ID.equals(BuiltInRegistries.ITEM.getKey(item).getNamespace())) {
                continue;
            }
            blocks++;
            List<Component> lines = new ArrayList<>();
            item.appendHoverText(new ItemStack(item), Item.TooltipContext.EMPTY,
                    net.minecraft.world.item.component.TooltipDisplay.DEFAULT, lines::add, TooltipFlag.NORMAL);
            if (!lines.isEmpty()) {
                talkative.add(BuiltInRegistries.ITEM.getKey(item) + " says " + lines);
            }
        }
        if (blocks < 6) {
            helper.fail("only " + blocks + " of this mod's blocks were found to check");
            return;
        }
        if (!talkative.isEmpty()) {
            helper.fail("these blocks explain themselves in the hand and should not: " + talkative);
            return;
        }
        helper.succeed();
    }

    /** And the things that do carry information still explain themselves. */
    @GameTest(template = "empty")
    public static void acardAndaDeckStillSayWhatTheyHold(GameTestHelper helper) {
        // Real ones, with something in them: an empty stack of either carries no component and has
        // nothing to say, which is correct and is not what this is about.
        dev.gathering.item.CardComponent card = dev.gathering.item.CardComponent.of(
                dev.gathering.core.card.CardIdentity.ofPrinting(java.util.UUID.randomUUID()));
        List<ItemStack> holding = List.of(
                dev.gathering.item.CardItem.of(card),
                dev.gathering.item.DeckItem.of(new dev.gathering.item.DeckComponent(
                        "A deck", "", java.util.Optional.empty(),
                        List.of(card), List.of(), List.of())));
        for (ItemStack stack : holding) {
            List<Component> lines = new ArrayList<>();
            stack.getItem().appendHoverText(stack, Item.TooltipContext.EMPTY,
                    net.minecraft.world.item.component.TooltipDisplay.DEFAULT, lines::add, TooltipFlag.NORMAL);
            if (lines.isEmpty()) {
                helper.fail(BuiltInRegistries.ITEM.getKey(stack.getItem())
                        + " says nothing about what it holds");
                return;
            }
        }
        helper.succeed();
    }

    /**
     * A card says what is printed on it, and one lying face down says none of it.
     * <p>The second half is the one that matters: a face-down card passed across a table is a secret, and a
     * tooltip is read by whoever is holding the item.
     */
    @GameTest(template = "empty")
    public static void aCardSaysWhatIsPrintedUnlessItIsFaceDown(GameTestHelper helper) {
        java.util.UUID printing = java.util.UUID.randomUUID();
        dev.gathering.network.CardSummary about = dev.gathering.network.CardSummary.of(
                new dev.gathering.core.card.CardMetadata(
                        printing, printing, "Serra Angel", "{3}{W}{W}", 5.0, "Creature - Angel", "Flying, vigilance",
                        java.util.Set.of("W"), java.util.Set.of("W"), List.of(), "normal", "dom", "Dominaria", "33",
                        dev.gathering.core.card.Rarity.UNCOMMON, false, true, true, false, false,
                        List.of("paper"), java.util.Map.of(), java.util.Map.of(), ""));
        var before = dev.gathering.service.CardNameLookup.Binding.current();
        List<String> up;
        List<String> down;
        try {
            dev.gathering.service.CardNameLookup.Binding.bind(new dev.gathering.service.CardNameLookup() {
                @Override
                public java.util.Optional<String> nameOf(dev.gathering.item.CardComponent card) {
                    return card.scryfallId().filter(printing::equals).map(known -> about.name());
                }

                @Override
                public java.util.Optional<dev.gathering.network.CardSummary> printed(
                        dev.gathering.item.CardComponent card) {
                    return card.scryfallId().filter(printing::equals).map(known -> about);
                }
            });
            up = saidOf(new dev.gathering.item.CardComponent(
                    java.util.Optional.of(printing), false, java.util.Optional.empty(), false));
            down = saidOf(new dev.gathering.item.CardComponent(
                    java.util.Optional.of(printing), false, java.util.Optional.empty(), true));
        } finally {
            dev.gathering.service.CardNameLookup.Binding.bind(before);
        }
        helper.assertTrue(up.stream().anyMatch(line -> line.contains("3WW") && line.contains("Angel")),
                "A card does not say what it costs and what it is: " + up);
        helper.assertTrue(up.stream().anyMatch(line -> line.toLowerCase(java.util.Locale.ROOT).contains("uncommon")),
                "A card does not say how rare it is: " + up);
        helper.assertTrue(down.stream().noneMatch(line -> line.contains("3WW") || line.contains("Angel")
                        || line.toLowerCase(java.util.Locale.ROOT).contains("uncommon")),
                "A card lying face down says what it is: " + down);
        helper.succeed();
    }

    private static List<String> saidOf(dev.gathering.item.CardComponent card) {
        ItemStack stack = dev.gathering.item.CardItem.of(card);
        List<Component> lines = new ArrayList<>();
        stack.getItem().appendHoverText(stack, Item.TooltipContext.EMPTY,
                net.minecraft.world.item.component.TooltipDisplay.DEFAULT, lines::add, TooltipFlag.NORMAL);
        return lines.stream().map(Component::getString).toList();
    }
}
