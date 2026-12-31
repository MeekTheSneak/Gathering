package dev.gathering.client;

import com.mojang.serialization.MapCodec;
import dev.gathering.Gathering;
import dev.gathering.item.DeckItem;
import dev.gathering.item.TrophyItem;
import java.util.function.BiConsumer;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * What color a deck's box and a trophy's metal are drawn in a hand, by the names an item's definition gives them.
 * <p>The colors are the items' own to say ({@link DeckItem#tintOf} and {@link TrophyItem#tintOf}); these are only
 * the way the game asks. A table's felt has none, because a table in a bag is always undyed.
 */
public final class ItemTints {

    private ItemTints() {
    }

    /** Every tint there is and its name, for the loader to register. */
    public static void forEach(BiConsumer<Identifier, MapCodec<? extends ItemTintSource>> named) {
        named.accept(Gathering.id("deck"), OfADeck.CODEC);
        named.accept(Gathering.id("trophy"), OfATrophy.CODEC);
    }

    public record OfADeck() implements ItemTintSource {

        public static final MapCodec<OfADeck> CODEC = MapCodec.unit(new OfADeck());

        @Override
        public int calculate(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity owner) {
            return DeckItem.tintOf(stack, 0);
        }

        @Override
        public MapCodec<OfADeck> type() {
            return CODEC;
        }
    }

    public record OfATrophy() implements ItemTintSource {

        public static final MapCodec<OfATrophy> CODEC = MapCodec.unit(new OfATrophy());

        @Override
        public int calculate(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity owner) {
            return TrophyItem.tintOf(stack, 0);
        }

        @Override
        public MapCodec<OfATrophy> type() {
            return CODEC;
        }
    }
}
