package dev.gathering.item;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * An item, as 1.21.1 knows one: what the newer game asks of an item, put to it by this one.
 * <p>The mod's items are written once, in the newer game's shape, and are read as extending this for 1.21.1.
 */
public abstract class OlderItem extends Item {

    protected OlderItem(Properties properties) {
        super(properties);
    }

    /**
     * Where a newer game takes what became of it, 1.21.1 takes that and the stack the hand is to hold: whatever
     * it holds by then. It says "done" on the server without swinging the arm a second time.
     */
    @Override
    public final InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        InteractionResult result = used(level, player, hand);
        return new InteractionResultHolder<>(
                result == InteractionResult.SUCCESS && !level.isClientSide() ? InteractionResult.CONSUME : result,
                player.getItemInHand(hand));
    }

    public InteractionResult used(Level level, Player player, InteractionHand hand) {
        return super.use(level, player, hand).getResult();
    }

    @Override
    public final void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level instanceof ServerLevel server) {
            inventoryTick(stack, server, entity, selected ? EquipmentSlot.MAINHAND : null);
        }
    }

    public void inventoryTick(ItemStack stack, ServerLevel level, Entity entity, EquipmentSlot slot) {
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
