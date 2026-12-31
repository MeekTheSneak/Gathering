package dev.gathering.server;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

/**
 * What this mod writes into the game's saves, in 1.21.1's own words for it.
 * <p>The newer copy of this file says what each of these is for. Here they are the game's own methods.
 */
public final class SavedTags {

    private SavedTags() {
    }

    /**
     * The list under this key, whatever it holds.
     * <p>1.21.1 wants to be told what the list is of, and answers with an empty one if that is wrong. The newer
     * game does not ask. Nothing here keeps two kinds of thing under one key, so neither does this.
     */
    public static ListTag list(CompoundTag tag, String key) {
        return tag.get(key) instanceof ListTag list ? list : new ListTag();
    }

    public static boolean hasUuid(CompoundTag tag, String key) {
        return tag.hasUUID(key);
    }

    public static UUID uuid(CompoundTag tag, String key) {
        return tag.getUUID(key);
    }

    public static UUID uuid(Tag tag) {
        return NbtUtils.loadUUID(tag);
    }

    public static void putUuid(CompoundTag tag, String key, UUID id) {
        tag.putUUID(key, id);
    }

    public static Tag uuidTag(UUID id) {
        return NbtUtils.createUUID(id);
    }

    public static CompoundTag stack(ItemStack stack, HolderLookup.Provider registries) {
        return (CompoundTag) stack.save(registries);
    }

    public static Optional<ItemStack> readStack(HolderLookup.Provider registries, CompoundTag tag) {
        return ItemStack.parse(registries, tag);
    }
}
