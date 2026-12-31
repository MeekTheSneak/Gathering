package dev.gathering.item;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

/**
 * A block in the hand, as 1.21.1 knows one. See {@link OlderItem}.
 */
public abstract class OlderBlockItem extends BlockItem {

    protected OlderBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public final void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines,
            TooltipFlag flag) {
        appendHoverText(stack, context, lines::add, flag);
    }

    public void appendHoverText(ItemStack stack, TooltipContext context, Consumer<Component> lines,
            TooltipFlag flag) {
    }
}
