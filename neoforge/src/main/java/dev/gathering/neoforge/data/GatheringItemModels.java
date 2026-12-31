package dev.gathering.neoforge.data;

import dev.gathering.Gathering;
import dev.gathering.client.CardItemRenderer;
import dev.gathering.client.ItemTints;
import dev.gathering.client.PackItemRenderer;
import dev.gathering.item.GatheringContent;
import java.util.stream.Stream;
import net.minecraft.client.data.models.BlockModelGenerators;
import net.minecraft.client.data.models.ItemModelGenerators;
import net.minecraft.client.data.models.ModelProvider;
import net.minecraft.client.data.models.model.ItemModelUtils;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/**
 * What draws each item: one definition for every item this mod has, generated rather than hand-written so that
 * an item with none fails {@code runData} instead of being a purple cube in game.
 * <p>The models they name are the hand-authored ones, whose transforms are meant to be edited by hand. The blocks'
 * own states and models are hand-authored too, so none are asked of this.
 * <p>The mod's own UI art is all that ships in the jar. Card faces are never textures here;
 * they are fetched by each client from Scryfall at runtime.
 */
public final class GatheringItemModels extends ModelProvider {

    public GatheringItemModels(PackOutput output) {
        super(output, Gathering.MOD_ID);
    }

    @Override
    protected void registerModels(BlockModelGenerators blockModels, ItemModelGenerators itemModels) {
        // The card and the pack are drawn by the mod, which puts the real card art and the real set symbol on
        // them; the model named with each is only how it is held.
        itemModels.itemModelOutput.accept(GatheringContent.CARD.get(),
                ItemModelUtils.specialModel(modelOf("card"), new CardItemRenderer.Unbaked()));
        itemModels.itemModelOutput.accept(GatheringContent.PACK.get(),
                ItemModelUtils.specialModel(modelOf("pack"), new PackItemRenderer.Unbaked()));
        // The playable deck uses a native cuboid case, in the color of what is in it.
        itemModels.itemModelOutput.accept(GatheringContent.DECK.get(),
                ItemModelUtils.tintedModel(modelOf("deck_box"), new ItemTints.OfADeck()));
        itemModels.itemModelOutput.accept(GatheringContent.TROPHY.get(),
                ItemModelUtils.tintedModel(modelOf("trophy"), new ItemTints.OfATrophy()));
        // And everything else is a model of its own name.
        getKnownItems().map(Holder::value).filter(item -> !isDrawnSpecially(item)).forEach(item ->
                itemModels.itemModelOutput.accept(item, ItemModelUtils.plainModel(
                        modelOf(BuiltInRegistries.ITEM.getKey(item).getPath()))));
    }

    @Override
    protected Stream<? extends Holder<Block>> getKnownBlocks() {
        return Stream.empty();
    }

    private static boolean isDrawnSpecially(Item item) {
        return item == GatheringContent.CARD.get() || item == GatheringContent.PACK.get()
                || item == GatheringContent.DECK.get() || item == GatheringContent.TROPHY.get();
    }

    private static Identifier modelOf(String name) {
        return Gathering.id("item/" + name);
    }
}
