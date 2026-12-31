package dev.gathering.item;

import dev.gathering.Gathering;
import dev.gathering.block.TableBlock;
import dev.gathering.block.TableBlockEntity;
import dev.gathering.block.TableBlockItem;
import dev.gathering.registry.Registered;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * Everything the mod registers into vanilla registries, named once and bound by whichever
 * loader is running.
 * <p>The factories live here rather than in the loader modules so both loaders register
 * identical objects; only the registration mechanism differs between them, which is exactly
 * the size the platform-specific surface is supposed to be.
 */
public final class GatheringContent {

    public static final String CARD_ID = "card";
    public static final String DECK_ID = "deck";
    public static final String PACK_ID = "pack";
    public static final String MANA_COIN_ID = "mana_coin";
    public static final String TROPHY_ID = "trophy";
    public static final String TABLE_ID = "table";

    /**
     * The tables that are not wooden.
     * <p>A cosmetic family with identical function, which the brief has always asked for: a
     * table is a table whatever it is made of, they cluster into one another regardless of
     * skin, and nothing in the game asks which one it is sitting at. Only the look changes -
     * and the look changes properly, in the shape as well as the material, because a stone
     * table that is the wooden one with a different texture is a recolor rather than a table
     * somebody would choose for a build.
     */
    public static final String COBBLESTONE_TABLE_ID = "cobblestone_table";
    public static final String BLACKSTONE_TABLE_ID = "blackstone_table";
    public static final String CRYING_OBSIDIAN_TABLE_ID = "crying_obsidian_table";
    public static final String COLLECTION_ID = "collection";
    public static final String SEALED_ID = "sealed";
    public static final String SHOP_COUNTER_ID = "shop_counter";
    public static final String SCOREKEEPERS_DESK_ID = "scorekeepers_desk";
    public static final String CHAIR_ID = "chair";
    public static final String DISPLAY_CASE_ID = "display_case";
    public static final String COBBLESTONE_CHAIR_ID = "cobblestone_chair";
    public static final String BLACKSTONE_CHAIR_ID = "blackstone_chair";
    public static final String CRYING_OBSIDIAN_CHAIR_ID = "crying_obsidian_chair";


    public static final Registered<Item> CARD = new Registered<>(CARD_ID);
    public static final Registered<Item> DECK = new Registered<>(DECK_ID);
    public static final Registered<Item> PACK = new Registered<>(PACK_ID);
    public static final Registered<Item> MANA_COIN = new Registered<>(MANA_COIN_ID);
    public static final Registered<Item> TROPHY = new Registered<>(TROPHY_ID);
    public static final Registered<Block> TROPHY_BLOCK = new Registered<>(TROPHY_ID);
    public static final Registered<BlockEntityType<dev.gathering.block.TrophyBlockEntity>>
            TROPHY_ENTITY = new Registered<>(dev.gathering.block.TrophyBlockEntity.ID);
    public static final Registered<Block> TABLE = new Registered<>(TABLE_ID);
    public static final Registered<Item> TABLE_ITEM = new Registered<>(TABLE_ID);
    public static final Registered<Block> COBBLESTONE_TABLE = new Registered<>(COBBLESTONE_TABLE_ID);
    public static final Registered<Item> COBBLESTONE_TABLE_ITEM = new Registered<>(COBBLESTONE_TABLE_ID);
    public static final Registered<Block> BLACKSTONE_TABLE = new Registered<>(BLACKSTONE_TABLE_ID);
    public static final Registered<Item> BLACKSTONE_TABLE_ITEM = new Registered<>(BLACKSTONE_TABLE_ID);
    public static final Registered<Block> CRYING_OBSIDIAN_TABLE =
            new Registered<>(CRYING_OBSIDIAN_TABLE_ID);
    public static final Registered<Item> CRYING_OBSIDIAN_TABLE_ITEM =
            new Registered<>(CRYING_OBSIDIAN_TABLE_ID);

    /**
     * The other woods every wooden thing in the mod is also made of.
     * <p>Every wood there is. Each wooden thing keeps the plain id for the wood it was already drawn in - the
     * chair is oak, the rest are dark oak - so a world built before this keeps its furniture, and the other
     * ten are named for their wood, the way vanilla names a door or a sign.
     * <p>Bamboo's planks are a block of bamboo mosaic's neighbour rather than a tree's, and the two nether
     * stems are not wood at all botanically; all three are planks in the hand and in the recipe book, which is
     * what a player means by "in every wood".
     */
    public static final java.util.List<String> WOODS = java.util.List.of(
            "oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "bamboo",
            "crimson", "warped");

    /**
     * What a wooden thing is: the same block, in one wood or another.
     * <p>Each carries the wood it was already drawn in, because they are not all the same one - the chair is
     * oak and the rest are dark oak - and that wood keeps the plain id. Getting this wrong registers a block
     * whose model was written for another name, which draws as the missing model and nothing else says so.
     * <p>{@code tools/woodwork.py} reads these lines to know which wood not to write.
     */
    public enum Woodwork {
        TABLE(TABLE_ID, "dark_oak"),
        CHAIR(CHAIR_ID, "oak"),
        SHOP_COUNTER(SHOP_COUNTER_ID, "dark_oak"),
        COLLECTION(COLLECTION_ID, "dark_oak"),
        SCOREKEEPERS_DESK(SCOREKEEPERS_DESK_ID, "dark_oak"),
        DISPLAY_CASE(DISPLAY_CASE_ID, "dark_oak");

        private final String plain;
        private final String plainWood;

        Woodwork(String plain, String plainWood) {
            this.plain = plain;
            this.plainWood = plainWood;
        }

        /** The wood this thing is already drawn in, which keeps the plain id. */
        public String plainWood() {
            return plainWood;
        }

        /** The id of this thing in this wood: {@code spruce_table}, and the plain {@code table} for its own wood. */
        public String idFor(String wood) {
            return wood == null || wood.isBlank() || plainWood.equals(wood) ? plain : wood + "_" + plain;
        }
    }

    /** One wooden block in one wood: what to register, and where its block and item are bound. */
    public record WoodVariant(Woodwork kind, String wood, String id,
            Registered<Block> block, Registered<Item> item) {

        public Block createBlock() {
            return switch (kind) {
                case TABLE -> createTable(id);
                case CHAIR -> createChair(id);
                case SHOP_COUNTER -> createShopCounter(id);
                case COLLECTION -> createCollection(id);
                case SCOREKEEPERS_DESK -> createScorekeepersDesk(id);
                case DISPLAY_CASE -> createDisplayCase(id);
            };
        }

        public Item createItem() {
            return switch (kind) {
                case TABLE -> new TableBlockItem(block.get(), blockItem(id));
                case CHAIR -> new BlockItem(block.get(), blockItem(id));
                case SHOP_COUNTER -> new BlockItem(block.get(), blockItem(id));
                case COLLECTION -> new BlockItem(block.get(), blockItem(id).stacksTo(1));
                case SCOREKEEPERS_DESK -> new BlockItem(block.get(), blockItem(id));
                case DISPLAY_CASE -> new BlockItem(block.get(), blockItem(id));
            };
        }
    }

    private static final java.util.List<WoodVariant> WOOD_VARIANTS = everyWood();

    private static java.util.List<WoodVariant> everyWood() {
        java.util.List<WoodVariant> made = new java.util.ArrayList<>();
        for (Woodwork kind : Woodwork.values()) {
            for (String wood : WOODS) {
                if (wood.equals(kind.plainWood())) {
                    continue;
                }
                String id = kind.idFor(wood);
                made.add(new WoodVariant(kind, wood, id, new Registered<>(id), new Registered<>(id)));
            }
        }
        return java.util.List.copyOf(made);
    }

    /**
     * Every wooden block in every wood but dark oak, which the plain ids already are. Walked by both loaders
     * to register them, and by everything that has to name all of one kind - the block entities' valid blocks,
     * the creative tab, Create's display sources.
     */
    public static java.util.List<WoodVariant> woodVariants() {
        return WOOD_VARIANTS;
    }

    /** Every wooden block of one kind in the other woods. */
    public static java.util.List<WoodVariant> woodVariants(Woodwork kind) {
        return WOOD_VARIANTS.stream().filter(variant -> variant.kind() == kind).toList();
    }

    /** Every block of this kind, the plain dark oak one first. */
    public static java.util.List<Registered<Block>> allOf(Woodwork kind) {
        java.util.List<Registered<Block>> all = new java.util.ArrayList<>();
        all.add(switch (kind) {
            case TABLE -> TABLE;
            case CHAIR -> CHAIR;
            case SHOP_COUNTER -> SHOP_COUNTER;
            case COLLECTION -> COLLECTION;
            case SCOREKEEPERS_DESK -> SCOREKEEPERS_DESK;
            case DISPLAY_CASE -> DISPLAY_CASE;
        });
        woodVariants(kind).forEach(variant -> all.add(variant.block()));
        return java.util.List.copyOf(all);
    }

    /**
     * Every block whose fabric takes dye, in every wood.
     * <p>Listed once, because both loaders register the same color handler and the list had been written
     * out by hand on each - which is how the ten wooden shop counters, desks and cabinets ended up with a
     * felt property nothing tinted: dyeing a spruce cabinet changed its state and not its color.
     */
    public static java.util.List<Registered<Block>> everyDyedBlock() {
        java.util.List<Registered<Block>> all = new java.util.ArrayList<>(java.util.List.of(
                SHOP_COUNTER, SCOREKEEPERS_DESK, COLLECTION, CHAIR, DISPLAY_CASE,
                COBBLESTONE_CHAIR, BLACKSTONE_CHAIR, CRYING_OBSIDIAN_CHAIR));
        for (Woodwork kind : java.util.List.of(Woodwork.SHOP_COUNTER, Woodwork.SCOREKEEPERS_DESK,
                Woodwork.COLLECTION, Woodwork.CHAIR, Woodwork.DISPLAY_CASE)) {
            woodVariants(kind).forEach(variant -> all.add(variant.block()));
        }
        return java.util.List.copyOf(all);
    }

    /** Every table, in the order they are offered: the four materials, then the same table in every wood. */
    public static java.util.List<Registered<Block>> tables() {
        java.util.List<Registered<Block>> all = new java.util.ArrayList<>(java.util.List.of(
                TABLE, COBBLESTONE_TABLE, BLACKSTONE_TABLE, CRYING_OBSIDIAN_TABLE));
        woodVariants(Woodwork.TABLE).forEach(variant -> all.add(variant.block()));
        return java.util.List.copyOf(all);
    }

    /**
     * The one item of each wooden kind that kept the plain id, because it was already drawn in
     * that wood: the chair is oak, the rest are dark oak.
     */
    private static Registered<Item> plainItemOf(Woodwork kind) {
        return switch (kind) {
            case TABLE -> TABLE_ITEM;
            case CHAIR -> CHAIR_ITEM;
            case SHOP_COUNTER -> SHOP_COUNTER_ITEM;
            case COLLECTION -> COLLECTION_ITEM;
            case SCOREKEEPERS_DESK -> SCOREKEEPERS_DESK_ITEM;
            case DISPLAY_CASE -> DISPLAY_CASE_ITEM;
        };
    }

    /** The same kind of thing cut from stone instead of planks, where there is one. */
    private static java.util.List<Registered<Item>> stoneItemsOf(Woodwork kind) {
        return switch (kind) {
            case TABLE -> java.util.List.of(
                    COBBLESTONE_TABLE_ITEM, BLACKSTONE_TABLE_ITEM, CRYING_OBSIDIAN_TABLE_ITEM);
            case CHAIR -> java.util.List.of(
                    COBBLESTONE_CHAIR_ITEM, BLACKSTONE_CHAIR_ITEM, CRYING_OBSIDIAN_CHAIR_ITEM);
            default -> java.util.List.of();
        };
    }

    /**
     * Every one of a kind of furniture, as items, in the order a player expects to see them.
     * <p>The woods in {@link #WOODS} order with the plain one standing in its own wood's place,
     * then the same thing cut from stone. There is no default variant of anything: {@code table}
     * <em>is</em> the dark oak table and {@code chair} <em>is</em> the oak chair, so they belong
     * between acacia and mangrove, and beside spruce, rather than sitting on their own at the
     * front of the menu looking like the real one with ten recolors after it.
     */
    public static java.util.List<Registered<Item>> itemsOf(Woodwork kind) {
        java.util.Map<String, Registered<Item>> byWood = new java.util.LinkedHashMap<>();
        for (WoodVariant variant : woodVariants(kind)) {
            byWood.put(variant.wood(), variant.item());
        }
        java.util.List<Registered<Item>> all = new java.util.ArrayList<>();
        for (String wood : WOODS) {
            all.add(wood.equals(kind.plainWood()) ? plainItemOf(kind) : byWood.get(wood));
        }
        all.addAll(stoneItemsOf(kind));
        return java.util.List.copyOf(all);
    }

    /**
     * Every item the mod offers, in the order the creative menu shows them.
     * <p>One list, walked by both loaders. It was two hand-written lists, one per loader, which
     * is two places for a newly registered item to be left out of - and the order they agreed on
     * put every plain block at the front and all fifty wooden ones in a block at the end, so the
     * dark oak table sat eleven rows away from the spruce one.
     * <p>The cards and the coin first, because that is what the mod is; then the furniture, one
     * family at a time, each family whole.
     */
    public static java.util.List<Registered<Item>> creativeItems() {
        java.util.List<Registered<Item>> all = new java.util.ArrayList<>(
                java.util.List.of(CARD, DECK, PACK, SEALED, MANA_COIN, TROPHY));
        for (Woodwork kind : Woodwork.values()) {
            all.addAll(itemsOf(kind));
        }
        return java.util.List.copyOf(all);
    }

    public static final Registered<BlockEntityType<TableBlockEntity>> TABLE_ENTITY =
            new Registered<>(TableBlockEntity.ID);
    public static final Registered<Item> SEALED = new Registered<>(SEALED_ID);
    public static final Registered<Block> SHOP_COUNTER = new Registered<>(SHOP_COUNTER_ID);
    public static final Registered<Item> SHOP_COUNTER_ITEM = new Registered<>(SHOP_COUNTER_ID);
    public static final Registered<Block> COLLECTION = new Registered<>(COLLECTION_ID);
    public static final Registered<Item> COLLECTION_ITEM = new Registered<>(COLLECTION_ID);
    public static final Registered<BlockEntityType<dev.gathering.block.CollectionBlockEntity>>
            COLLECTION_ENTITY = new Registered<>(
                    dev.gathering.block.CollectionBlockEntity.ID);
    public static final Registered<Block> DISPLAY_CASE = new Registered<>(DISPLAY_CASE_ID);
    public static final Registered<Item> DISPLAY_CASE_ITEM = new Registered<>(DISPLAY_CASE_ID);
    public static final Registered<BlockEntityType<dev.gathering.block.DisplayCaseBlockEntity>>
            DISPLAY_CASE_ENTITY = new Registered<>(dev.gathering.block.DisplayCaseBlockEntity.ID);
    public static final Registered<Block> CHAIR = new Registered<>(CHAIR_ID);
    public static final Registered<Item> CHAIR_ITEM = new Registered<>(CHAIR_ID);
    public static final Registered<Block> COBBLESTONE_CHAIR = new Registered<>(COBBLESTONE_CHAIR_ID);
    public static final Registered<Item> COBBLESTONE_CHAIR_ITEM = new Registered<>(COBBLESTONE_CHAIR_ID);
    public static final Registered<Block> BLACKSTONE_CHAIR = new Registered<>(BLACKSTONE_CHAIR_ID);
    public static final Registered<Item> BLACKSTONE_CHAIR_ITEM = new Registered<>(BLACKSTONE_CHAIR_ID);
    public static final Registered<Block> CRYING_OBSIDIAN_CHAIR = new Registered<>(CRYING_OBSIDIAN_CHAIR_ID);
    public static final Registered<Item> CRYING_OBSIDIAN_CHAIR_ITEM = new Registered<>(CRYING_OBSIDIAN_CHAIR_ID);

    public static final Registered<net.minecraft.world.entity.EntityType<dev.gathering.block.ChairSeat>> CHAIR_SEAT =
            new Registered<>(dev.gathering.block.ChairSeat.ID);
    public static final Registered<Block> SCOREKEEPERS_DESK = new Registered<>(SCOREKEEPERS_DESK_ID);
    public static final Registered<Item> SCOREKEEPERS_DESK_ITEM = new Registered<>(SCOREKEEPERS_DESK_ID);
    public static final Registered<BlockEntityType<dev.gathering.block.ScorekeepersDeskBlockEntity>>
            SCOREKEEPERS_DESK_ENTITY = new Registered<>(dev.gathering.block.ScorekeepersDeskBlockEntity.ID);

    private GatheringContent() {
    }

    /** What an item is made from, told its own id, which the game asks for before it will make one. */
    private static Item.Properties item(String id) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, Gathering.id(id)));
    }

    /** The same, for the item that puts a block down, which goes by the block's name. */
    private static Item.Properties blockItem(String id) {
        return item(id).useBlockDescriptionPrefix();
    }

    private static BlockBehaviour.Properties block(String id) {
        return BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, Gathering.id(id)));
    }

    /** Cards never stack: two cards are two objects, even when they are the same printing. */
    public static Item createCard() {
        return new CardItem(item(CARD_ID).stacksTo(1));
    }

    public static Item createDeck() {
        return new DeckItem(item(DECK_ID).stacksTo(1));
    }

    /**
     * Packs stack, unlike cards and decks.
     * <p>Two sealed boosters of the same product are interchangeable in a way two cards never
     * are - nobody has looked inside either - so a box of thirty is one slot rather than
     * thirty, which is the difference between a display box being a thing you can carry and a
     * thing you cannot.
     */
    public static Item createPack() {
        return new PackItem(item(PACK_ID).stacksTo(16));
    }

    /**
     * The coin a card shop takes, and the only thing in the mod a player saves up.
     * <p>Stacks all the way, like every other currency in the game: a display box is
     * thirty-six of them and a trade holds two stacks, so anything less than a full stack
     * would put a ceiling on the shop that has nothing to do with what things cost.
     */
    public static Item createManaCoin() {
        return new ManaCoinItem(item(MANA_COIN_ID));
    }

    /**
     * The cup itself, which stands on a shelf.
     * <p>Metal, and no harder to take back up than a flower pot: a trophy is an ornament and
     * breaking one has to hand back the engraved cup rather than cost an afternoon.
     */
    public static Block createTrophyBlock() {
        return new dev.gathering.block.TrophyBlock(block(TROPHY_ID)
                .mapColor(MapColor.METAL)
                .strength(1.0f)
                .sound(SoundType.METAL)
                // A cup on a stem, which is nothing like a cube.
                .noOcclusion()
                // Pistons would take the block and leave the block entity, which is an engraving
                // deleted by a redstone accident.
                .pushReaction(PushReaction.IMMOVEABLE));
    }

    /** One to a tournament, so a stack of them is never a thing anybody has. */
    public static Item createTrophy() {
        return new TrophyItem(TROPHY_BLOCK.get(),
                blockItem(TROPHY_ID).stacksTo(1).rarity(net.minecraft.world.item.Rarity.RARE));
    }

    public static dev.gathering.block.TrophyBlockEntity createTrophyEntity(
            BlockPos pos, BlockState state) {
        return new dev.gathering.block.TrophyBlockEntity(pos, state);
    }

    /**
     * Boxes stack the way packs do, and for the same reason.
     * <p>Not as far, though. A box is a thing you buy one or two of and open; a chest with
     * sixteen cases in it is not a collection, it is a warehouse.
     */
    public static Item createSealed() {
        return new SealedItem(item(SEALED_ID).stacksTo(8));
    }

    /**
     * The counter a shopkeeper works behind.
     * <p>An ordinary workstation: put one down in a village and an unemployed villager takes
     * the job, exactly the way a lectern or a grindstone works. Nothing about it needs
     * explaining to somebody who has played Minecraft.
     */
    public static Block createShopCounter() {
        return createShopCounter(SHOP_COUNTER_ID);
    }

    private static Block createShopCounter(String id) {
        return new dev.gathering.block.ShopCounterBlock(block(id)
                .mapColor(MapColor.WOOD)
                .strength(2.5f)
                .sound(SoundType.WOOD)
                // Its cabinet stands a pixel back from the front of the block and stops short of the top, so
                // it is not the cube it claimed to be: the block under one lost its top face and you could
                // see through the floor along the front of the counter.
                .noOcclusion());
    }

    public static Item createShopCounterItem() {
        return new BlockItem(SHOP_COUNTER.get(), blockItem(SHOP_COUNTER_ID));
    }

    public static Block createTable() {
        return createTable(TABLE_ID);
    }

    private static Block createTable(String id) {
        return new TableBlock(block(id)
                .mapColor(MapColor.WOOD)
                .strength(2.0f)
                .sound(SoundType.WOOD)
                // The model is a table rather than a cube, so neighboring blocks must not
                // cull their faces against it.
                .noOcclusion()
                // A piston would push one quarter of a table and leave the other three, which
                // is a table broken in a way nothing else in the mod can produce.
                .pushReaction(PushReaction.IMMOVEABLE), TableBlock.Stand.WOOD);
    }

    public static Item createTableItem() {
        return new TableBlockItem(TABLE.get(), blockItem(TABLE_ID));
    }

    /**
     * A table cut from stone rather than built from planks.
     * <p>Everything that makes a table a table is in {@link TableBlock} and none of it is
     * here: this only says how heavy it is, what it sounds like, and what color it is on a
     * map. The rest - clustering, seats, the session, the dyeable felt - a stone table gets
     * by being a {@code TableBlock}, which is how every rule in the mod already asks.
     */
    private static Block createStoneTable(
            String id, TableBlock.Stand stand, MapColor color, float strength, int light) {
        return new TableBlock(block(id)
                .mapColor(color)
                .strength(strength)
                .sound(SoundType.STONE)
                .lightLevel(state -> light)
                .noOcclusion()
                .pushReaction(PushReaction.IMMOVEABLE), stand);
    }

    /** Rough and heavy: the table in a tavern, a dungeon, or anywhere built out of rubble. */
    public static Block createCobblestoneTable() {
        return createStoneTable(COBBLESTONE_TABLE_ID, TableBlock.Stand.COBBLESTONE, MapColor.STONE, 2.5f, 0);
    }

    /** Cut and polished, with a chiseled course under the top. For somewhere formal. */
    public static Block createBlackstoneTable() {
        return createStoneTable(BLACKSTONE_TABLE_ID, TableBlock.Stand.BLACKSTONE, MapColor.COLOR_BLACK, 3.0f, 0);
    }

    /**
     * One block of stone on a single plinth, and it glows.
     * <p>Dimmer than the vanilla block it is cut from: crying obsidian lights a room at ten,
     * and four quarters of a table doing that would be a lamp somebody plays cards on. Seven
     * reads as a glow at the table without lighting the building it is in.
     */
    public static Block createCryingObsidianTable() {
        return createStoneTable(CRYING_OBSIDIAN_TABLE_ID, TableBlock.Stand.PLINTH, MapColor.COLOR_BLACK, 5.0f, 7);
    }

    public static Item createCobblestoneTableItem() {
        return new TableBlockItem(COBBLESTONE_TABLE.get(), blockItem(COBBLESTONE_TABLE_ID));
    }

    public static Item createBlackstoneTableItem() {
        return new TableBlockItem(BLACKSTONE_TABLE.get(), blockItem(BLACKSTONE_TABLE_ID));
    }

    public static Item createCryingObsidianTableItem() {
        return new TableBlockItem(CRYING_OBSIDIAN_TABLE.get(), blockItem(CRYING_OBSIDIAN_TABLE_ID));
    }

    /**
     * The block entity itself. Building its {@code BlockEntityType} is each loader's job.
     * <p>{@code BlockEntityType.BlockEntitySupplier} is package-private in vanilla and only
     * public where a loader has access-transformed it, so the builder cannot be named here -
     * :common compiles against vanilla and nothing else. Both loaders have their own way to
     * build one; this keeps the part that is actually the mod on this side of the line and
     * leaves them two lines each.
     */
    public static TableBlockEntity createTableEntity(BlockPos pos, BlockState state) {
        return new TableBlockEntity(pos, state);
    }

    /**
     * Where a collection lives.
     * <p>Stone rather than wood, and harder than a table: this is the one block in the mod
     * with somebody's whole collection inside it, and a block that takes a moment to break is
     * a block nobody breaks by accident while clearing a wall.
     */
    public static Block createCollection() {
        return createCollection(COLLECTION_ID);
    }

    private static Block createCollection(String id) {
        return new dev.gathering.block.CollectionBlock(block(id)
                .mapColor(MapColor.COLOR_BROWN)
                .strength(3.0f)
                .sound(SoundType.WOOD)
                // Its drawers stand out in front of it and its back is a pixel short of the block, so it is not
                // the full cube it was drawn as: without this the game hid the faces of whatever was beside it,
                // and you could see through the world past the drawers.
                .noOcclusion()
                // Pistons would take the block and leave the block entity, which is a
                // collection deleted by a redstone accident.
                .pushReaction(PushReaction.IMMOVEABLE));
    }

    /**
     * One card under glass. Wood, glass and a wool mat, all of them vanilla: the case is a frame around
     * somebody else's card and has no art of its own to need.
     */
    public static Block createDisplayCase() {
        return createDisplayCase(DISPLAY_CASE_ID);
    }

    private static Block createDisplayCase(String id) {
        return new dev.gathering.block.DisplayCaseBlock(block(id)
                .mapColor(MapColor.WOOD)
                .strength(2.0f)
                .sound(SoundType.WOOD)
                // Glass and air, which is nothing like a cube.
                .noOcclusion());
    }

    public static Item createDisplayCaseItem() {
        return new BlockItem(DISPLAY_CASE.get(), blockItem(DISPLAY_CASE_ID));
    }

    public static Item createCollectionItem() {
        return new BlockItem(COLLECTION.get(), blockItem(COLLECTION_ID).stacksTo(1));
    }

    public static dev.gathering.block.CollectionBlockEntity createCollectionEntity(
            BlockPos pos, BlockState state) {
        return new dev.gathering.block.CollectionBlockEntity(pos, state);
    }

    /** Wood, like the lectern it borrows its look from, and as easy to move. */
    public static Block createScorekeepersDesk() {
        return createScorekeepersDesk(SCOREKEEPERS_DESK_ID);
    }

    private static Block createScorekeepersDesk(String id) {
        return new dev.gathering.block.ScorekeepersDeskBlock(block(id)
                .mapColor(MapColor.WOOD)
                .strength(2.5f)
                .sound(SoundType.WOOD)
                // A foot, a pedestal and a shelf, which is nothing like a cube.
                .noOcclusion());
    }

    /** Wood, and as light to move as any chair. */
    public static Block createChair() {
        return createChair(CHAIR_ID);
    }

    private static Block createChair(String id) {
        return new dev.gathering.block.ChairBlock(block(id)
                .mapColor(MapColor.WOOD)
                .strength(2.0f)
                .sound(SoundType.WOOD)
                .noOcclusion());
    }

    public static Item createChairItem() {
        return new BlockItem(CHAIR.get(), blockItem(CHAIR_ID));
    }

    /** Stone seating uses the same seat entity and interactions as the original wooden chair. */
    public static Block createStoneChair(String id, dev.gathering.block.MaterialChairBlock.Cut cut,
            net.minecraft.world.level.material.MapColor color, float hardness,
            net.minecraft.world.level.block.SoundType sound) {
        return new dev.gathering.block.MaterialChairBlock(block(id)
                .mapColor(color).strength(hardness).sound(sound).requiresCorrectToolForDrops().noOcclusion(), cut);
    }

    public static Item createStoneChairItem(String id, Block block) {
        return new BlockItem(block, blockItem(id));
    }

    /**
     * The invisible thing a player sitting in a chair rides: tiny, and never sent to be drawn as anything.
     * <p>It is never saved either, but that is the seat's own doing rather than the type's: the game will not
     * let anybody ride a type that says it cannot be saved. See {@link dev.gathering.block.ChairSeat}.
     */
    public static net.minecraft.world.entity.EntityType<dev.gathering.block.ChairSeat> createChairSeat() {
        return net.minecraft.world.entity.EntityType.Builder
                .<dev.gathering.block.ChairSeat>of(dev.gathering.block.ChairSeat::new, net.minecraft.world.entity.MobCategory.MISC)
                .sized(0.001f, 0.001f)
                .noSummon()
                .clientTrackingRange(10)
                .build(ResourceKey.create(Registries.ENTITY_TYPE, Gathering.id(dev.gathering.block.ChairSeat.ID)));
    }

    public static Item createScorekeepersDeskItem() {
        return new BlockItem(SCOREKEEPERS_DESK.get(), blockItem(SCOREKEEPERS_DESK_ID));
    }

    public static dev.gathering.block.ScorekeepersDeskBlockEntity createScorekeepersDeskEntity(
            BlockPos pos, BlockState state) {
        return new dev.gathering.block.ScorekeepersDeskBlockEntity(pos, state);
    }
}
