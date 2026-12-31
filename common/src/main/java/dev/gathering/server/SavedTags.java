package dev.gathering.server;

import com.mojang.serialization.Dynamic;
import com.mojang.serialization.MapCodec;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * What this mod writes into the game's saves, in the shapes it has always written it.
 * <p>The game stopped handing a block entity the tag it is saved in: it hands over somewhere to write
 * values to and somewhere to read them from. Everything here that saves itself builds a tag, though, and
 * a table saved before the change has to load after it - so the tag is built as it was and handed over
 * whole, key for key. The same goes for a player's id, which has always been four ints under one key, and
 * for a stack of items, which is the game's own form of one.
 */
public final class SavedTags {

    /** A whole tag, its keys written straight into whatever it is saved in rather than under one of its own. */
    private static final MapCodec<CompoundTag> WHOLE = MapCodec.assumeMapUnsafe(CompoundTag.CODEC);

    private SavedTags() {
    }

    /** Writes every key of this tag into what a block entity is being saved to. */
    public static void write(ValueOutput output, CompoundTag tag) {
        output.store(WHOLE, tag);
    }

    /** Everything a block entity was saved with, as the tag it was saved from. */
    public static CompoundTag read(ValueInput input) {
        return input.read(WHOLE).orElseGet(CompoundTag::new);
    }

    /** Whether there is an id under this key. A key holding anything else is not one. */
    public static boolean hasUuid(CompoundTag tag, String key) {
        return tag.get(key) instanceof IntArrayTag ints && ints.size() == 4;
    }

    /**
     * The id under this key.
     *
     * @throws IllegalArgumentException if there is not one, as reading one that is not there always has
     */
    public static UUID uuid(CompoundTag tag, String key) {
        return uuid(tag.get(key));
    }

    /**
     * The id this is.
     *
     * @throws IllegalArgumentException if it is not one
     */
    public static UUID uuid(Tag tag) {
        if (!(tag instanceof IntArrayTag ints) || ints.size() != 4) {
            throw new IllegalArgumentException("Expected an id, which is four ints, and found " + tag);
        }
        return UUIDUtil.uuidFromIntArray(ints.getAsIntArray());
    }

    /** Puts an id under this key. */
    public static void putUuid(CompoundTag tag, String key, UUID id) {
        tag.put(key, uuidTag(id));
    }

    /** An id by itself, for a list of them. */
    public static Tag uuidTag(UUID id) {
        return new IntArrayTag(UUIDUtil.uuidToIntArray(id));
    }

    /**
     * A stack as the game saves one, and the version of the game that saved it.
     *
     * @throws IllegalStateException if it is empty or cannot be written, as saving one always has
     */
    public static CompoundTag stack(ItemStack stack, HolderLookup.Provider registries) {
        return NbtUtils.addCurrentDataVersion((CompoundTag) ItemStack.CODEC
                .encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), stack).getOrThrow());
    }

    /**
     * The stack this was saved from, or nothing if it cannot be read - an item no longer in the game, say.
     * <p>Brought up to date first. The game does that to its own saves and cannot to these: they are in files
     * of this mod's, or in blocks it does not know. Read as it stood, an enchanted prize from before an update
     * came back plain, because the game had changed how it writes an enchantment.
     */
    public static Optional<ItemStack> readStack(HolderLookup.Provider registries, CompoundTag tag) {
        Dynamic<Tag> current = DataFixers.getDataFixer().update(References.ITEM_STACK,
                new Dynamic<>(NbtOps.INSTANCE, tag), NbtUtils.getDataVersion(tag, BEFORE_IT_WAS_WRITTEN_DOWN),
                SharedConstants.getCurrentVersion().dataVersion().version());
        return ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), current.getValue())
                .resultOrPartial(problem -> LOGGER.error("Could not read a saved item: {}", problem));
    }

    /** Minecraft 1.21.1, the only version this mod ran on before a stack said which one had saved it. */
    private static final int BEFORE_IT_WAS_WRITTEN_DOWN = 3955;

    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(SavedTags.class);
}
