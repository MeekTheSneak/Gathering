package dev.gathering.client;

import dev.gathering.item.DeckItem;
import dev.gathering.item.GatheringContent;
import dev.gathering.item.TrophyItem;
import dev.gathering.registry.Registered;
import java.util.function.BiConsumer;
import net.minecraft.client.color.item.ItemColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/**
 * What color a deck's box, a trophy's metal and a table's felt are drawn in a hand.
 * <p>1.21.1 wants a table's felt said for its item as well as for its block, though a table in a bag is always
 * undyed: the item is drawn from the block's own model, which leaves the felt to be colored.
 */
public final class ItemTints {

    private ItemTints() {
    }

    /** Every item that takes a color, with what says which. */
    public static void forEach(BiConsumer<ItemColor, Item> tinted) {
        for (Registered<Block> table : GatheringContent.tables()) {
            tinted.accept((stack, tint) -> TableColors.itemTintOf(tint), table.get().asItem());
        }
        tinted.accept(DeckItem::tintOf, GatheringContent.DECK.get());
        tinted.accept(TrophyItem::tintOf, GatheringContent.TROPHY.get());
    }
}
