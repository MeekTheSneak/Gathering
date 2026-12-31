package dev.gathering.core.config;

import dev.gathering.core.sealed.LootSource;
import dev.gathering.core.table.TableCluster;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * One server's settings, read.
 * <p>Modes are config, not forks. A server runs import mode, collection mode, or both, and
 * that is a choice made in one file rather than by installing a different build - which is
 * why this exists at all, and why every switch has a working default so a server that never
 * opens the file still runs.
 * <p>What it will not do is fail quietly. A value out of range is clamped and said out loud,
 * a combination that cannot work is corrected and said out loud, and a setting nobody
 * recognizes is reported. All three go in {@link #notes}, because a server owner reading
 * their config file and a server behaving differently from it is the one problem no amount of
 * in-game polish can rescue.
 * <p>Pure. Reading the file off disk and writing the default one belong to the layer that has
 * a folder.
 */
public record GatheringConfig(
        Modes modes,
        Importing importing,
        Collecting collecting,
        Tables tables,
        Ante ante,
        Events events,
        Cards cards,
        List<String> notes) {

    /**
     * Where card data comes from.
     *
     * @param bulkData whether this server keeps a local copy of Scryfall's bulk card file and answers
     *                 lookups from it, asking the API only for what the copy does not have. About a
     *                 hundred megabytes of disk and a minute or two on first start, for lookups that
     *                 no longer wait on Scryfall's rate limit. Read when the server starts.
     */
    public record Cards(boolean bulkData) {
    }

    /**
     * Tournaments.
     *
     * @param hostCooldownMinutes how long after hosting one tournament a player waits to create
     *                            another. How many they run at once is not limited by this: a
     *                            tournament is one per Scorekeeper's Desk, not one per host
     * @param ratedMinPlayers     the fewest distinct players a finished tournament needs for its
     *                            results to move ratings
     */
    public record Events(int hostCooldownMinutes, int ratedMinPlayers) {
    }

    /**
     * The master switches.
     *
     * @param replays who may watch a casual game back. Participants by default: a replay shows
     *                every hand and every library in order, none of which was public at the
     *                table, and the same decks meet again. A tournament's matches are not
     *                governed by this - they are public once the tournament is over, whatever
     *                this says, and nothing is kept at all when it says off.
     */
    public record Modes(boolean importEnabled, boolean collectionEnabled, Replays replays) {
    }

    /**
     * Who a kept game is shown to.
     * <p>Three states rather than a switch because the middle one is the one most servers
     * actually want: a group can settle their own argument about what was on top of the
     * library without a stranger reading their deck for the rematch.
     */
    public enum Replays {

        /** Casual games are anybody's to watch, as tournament matches are once the event is over. */
        PUBLIC,

        /** Casual games only by the people who played them; tournament matches once the event is over. */
        PARTICIPANTS,

        /** Nothing is kept at all. */
        OFF;

        /** What a word in the file means, or nothing where it is not one of them. */
        static java.util.Optional<Replays> named(String raw) {
            return java.util.Optional.ofNullable(switch (raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT)) {
                case "public", "on", "true", "everybody" -> PUBLIC;
                case "participants", "players", "table" -> PARTICIPANTS;
                case "off", "false", "none", "no", "never", "disabled" -> OFF;
                default -> null;
            });
        }

        /** Whether a finished game is written down at all. */
        public boolean keeps() {
            return this != OFF;
        }

        @Override
        public String toString() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * @param formats informational only; the deck check is offered per game, never enforced
     */
    public record Importing(boolean allowAllPlayers, List<String> formats) {
    }

    public record Collecting(
            List<String> packLootSources,
            List<String> lootSets,
            int lootRecentSets,
            boolean sealedStoreEnabled,
            String sealedPriceItem,
            String sealedPriceBlock,
            int sealedPriceBlockWorth,
            int sealedPriceBooster,
            int sealedRotationHours,
            int villageShopWeight,
            String currentSet,
            String boosterModel,
            String starterSet,
            String starterProduct) {

        /**
         * Whether this server hands somebody two boosters for finishing the guided first game.
         * <p>Off by an empty set code rather than by a separate flag, because "which set" and
         * "whether at all" are the same question: a server that names no set is a server that
         * gives nothing, and one operator setting is easier to reason about than two that can
         * disagree.
         */
        public boolean givesAStarter() {
            return starterSet != null && !starterSet.isBlank();
        }
    }

    public record Tables(int maxTablesLoaded, int maxClusterTables, int maxCardsPerSession) {
    }

    public record Ante(
            boolean enabled, int cardsPerPlayer, List<String> exclusions,
            boolean allowPerTableOptOut) {

        /**
         * The most any one player may be asked to stake.
         * <p>Named here because it is the number the pot's own bound is worked out from -
         * see {@link dev.gathering.core.ante.AntePot#MOST_IN_A_POT} - rather than a figure
         * repeated at the clamp below and forgotten by everything downstream of it.
         */
        public static final int MOST_PER_PLAYER = 10;
    }

    public GatheringConfig {
        notes = notes == null ? List.of() : List.copyOf(notes);
    }

    /**
     * Settings the file describes and this version does not act on yet, and what is missing.
     * <p>The file is written from the design rather than from what happens to be finished, so
     * a server owner can see the shape of the thing. That is only honest as long as changing
     * one of these says so: a setting that is read, kept, and never consulted is a server
     * running differently from the file its owner is reading, which is the one failure a
     * config file cannot recover from.
     * <p>Entries come off this list as the feature behind them lands.
     */
    private static final java.util.Map<String, String> NOT_BUILT_YET = java.util.Map.ofEntries(
            java.util.Map.entry("table.max_tables_loaded", "a limit on tables kept loaded"),
            java.util.Map.entry("table.max_cluster_tables", "a cluster cap other than four"));

    /**
     * Where sealed product turns up on a server that has not said otherwise.
     * <p>Every source there is, because a server that switched collecting on wants the
     * feature. Turning one off is a decision worth making deliberately; having one silently
     * absent from the file you were given is not.
     */
    private static final List<String> DEFAULT_LOOT_SOURCES = List.of(
            LootSource.STRUCTURES.configName(),
            LootSource.MOBS.configName(),
            LootSource.FISHING.configName(),
            LootSource.DIGGING.configName());

    /**
     * What the shop takes for sealed product on a server that has not said otherwise.
     * <p>The Mana Coin, and not emeralds. An emerald is farmed - a trading hall makes them by
     * the stack without anybody leaving the village - so pricing in one made the shop the
     * cheapest path to a collection and exploring an optional flourish. A coin is only ever
     * found in a chest somewhere. A server that would rather sell for emeralds says so in this
     * one line; any item works.
     */
    public static final String DEFAULT_PRICE_ITEM = "gathering:mana_coin";

    /**
     * And the larger denomination, which for the coin is the coin.
     * <p>There is no block of Mana Coins and there will not be one. Naming the coin twice with
     * a worth of one means a dear thing is paid for in two piles of coins rather than not at
     * all - see {@link dev.gathering.core.sealed.ShopPrice} - which caps what a coin economy
     * can buy at two stacks, on purpose: a case of six display boxes is not something you
     * carry home from a cave.
     */
    public static final String DEFAULT_PRICE_BLOCK = DEFAULT_PRICE_ITEM;

    /** What {@code loot_sets} means by "whatever is current". */
    public static final String LOOT_SETS_CURRENT = "current";

    /** And by "the last few releases", however many {@code loot_recent_sets} says. */
    public static final String LOOT_SETS_RECENT = "recent";

    /** And by "everything Wizards ever put in a booster". */
    public static final String LOOT_SETS_ALL = "all";

    /**
     * How often a village builds a card shop, against a plains house pool weighing eighty-seven.
     * <p>Sixty gives between six and nine villages in ten one, depending on the biome, which is what the owner
     * asked for after eight meant going looking for a shop rather than coming across one. Twenty was worked out
     * to do that and did not: counted over generated villages it was three plains villages in ten and no desert
     * one at all, because a house is only built where its whole length fits and the shop is one of the longest.
     */
    public static final int DEFAULT_VILLAGE_SHOP_WEIGHT = 60;

    /**
     * Which sets a server's packs come from when it has not said.
     * <p>All of them. This used to be the current set alone, on the reasoning that a server
     * pinned to one release is what most people mean by turning collecting on - but what it
     * actually meant is that everything anybody ever fished out of the sea was from the same
     * three months of Magic, and a collection is a thing you build out of the whole game. A
     * server that wants an era or a season names it; a server that says nothing gets Magic.
     * <p>It costs a longer list at startup and nothing else: the sealed data for a set is
     * fetched when something needs it, not when the list is worked out.
     */
    private static final List<String> DEFAULT_LOOT_SETS = List.of(LOOT_SETS_ALL);

    /** Every setting name this understands, so a typo in the file can be spotted. */
    public static Set<String> knownKeys() {
        return new LinkedHashSet<>(List.of(
                // Which version of the settings this file was written for; see SettingsUpgrade.
                SettingsUpgrade.VERSION_KEY,
                "modes.import_enabled",
                "modes.collection_enabled",
                "modes.replays",
                "import.allow_all_players",
                "import.formats",
                "collection.pack_loot_sources",
                "collection.loot_sets",
                "collection.loot_recent_sets",
                "collection.sealed_store_enabled",
                "collection.sealed_price_item",
                "collection.sealed_price_block",
                "collection.sealed_price_block_worth",
                "collection.sealed_price_booster",
                "collection.sealed_rotation_hours",
                "collection.village_shop_weight",
                "collection.current_set",
                "collection.booster_model",
                // Both read a few lines below and consumed by the starter boosters. They
                // were not here, so the settings command answered "no setting called that",
                // they never listed or completed, and the config reader printed a note at
                // every start telling the operator that a line the server was in fact
                // reading was not a setting this version knows.
                "collection.starter_set",
                "collection.starter_product",
                "table.max_tables_loaded",
                "table.max_cluster_tables",
                "table.max_cards_per_session",
                "ante.enabled",
                "ante.cards_per_player",
                "ante.exclusions",
                "ante.allow_per_table_opt_out",
                "events.host_cooldown_minutes",
                "events.rated_min_players",
                "cards.bulk_data"));
    }

    /** What a server that has never touched the file runs as. */
    public static GatheringConfig defaults() {
        try {
            return read(Toml.empty());
        } catch (TomlException impossible) {
            throw new IllegalStateException("The defaults cannot be unreadable", impossible);
        }
    }

    public static GatheringConfig read(Toml toml) throws TomlException {
        List<String> notes = new ArrayList<>();

        boolean importEnabled = toml.flag("modes.import_enabled", true);
        // Collecting is what a default server is. A card conjured out of a decklist and a
        // card opened out of a pack cannot both be ordinary at the same table - the first
        // makes the second pointless - so out of the box cards are things you find, and
        // importing is the operator's tool for testing, running an event, or handing
        // somebody a deck. A server that would rather everyone typed their own says so in
        // one line: import.allow_all_players.
        boolean collectionEnabled = toml.flag("modes.collection_enabled", true);
        Replays replays = replays(toml.string("modes.replays", "participants"), notes);

        Importing importing = new Importing(
                toml.flag("import.allow_all_players", false),
                List.copyOf(toml.strings("import.formats", List.of("commander"))));

        Collecting collecting = new Collecting(
                lootSources(toml.strings("collection.pack_loot_sources", DEFAULT_LOOT_SOURCES), notes),
                lootSets(toml.strings("collection.loot_sets", DEFAULT_LOOT_SETS), notes),
                noted("collection.loot_recent_sets",
                        clamped(toml.number("collection.loot_recent_sets", 12), 1, 64,
                                "collection.loot_recent_sets", notes), 12, notes),
                noted("collection.sealed_store_enabled",
                        toml.flag("collection.sealed_store_enabled", true), true, notes),
                noted("collection.sealed_price_item",
                        toml.string("collection.sealed_price_item", DEFAULT_PRICE_ITEM),
                        DEFAULT_PRICE_ITEM, notes),
                noted("collection.sealed_price_block",
                        toml.string("collection.sealed_price_block", DEFAULT_PRICE_BLOCK),
                        DEFAULT_PRICE_BLOCK, notes),
                noted("collection.sealed_price_block_worth",
                        clamped(toml.number("collection.sealed_price_block_worth", 1), 1, 64,
                                "collection.sealed_price_block_worth", notes), 1, notes),
                noted("collection.sealed_price_booster",
                        clamped(toml.number("collection.sealed_price_booster", 1), 1, 512,
                                "collection.sealed_price_booster", notes), 1, notes),
                noted("collection.sealed_rotation_hours",
                        clamped(toml.number("collection.sealed_rotation_hours", 1), 1, 24 * 7,
                                "collection.sealed_rotation_hours", notes), 1, notes),
                noted("collection.village_shop_weight",
                        clamped(toml.number("collection.village_shop_weight", DEFAULT_VILLAGE_SHOP_WEIGHT), 0, 64,
                                "collection.village_shop_weight", notes), DEFAULT_VILLAGE_SHOP_WEIGHT, notes),
                noted("collection.current_set",
                        toml.string("collection.current_set", "auto").trim().toLowerCase(Locale.ROOT),
                        "auto", notes),
                toml.string("collection.booster_model", "play").trim().toLowerCase(Locale.ROOT),
                // Foundations Jumpstart, which is sold one color at a time and is therefore
                // the one product a "pick two colors" screen can honestly hand out. Set to
                // nothing to give no starter at all: this is the only thing in the guided
                // first game that puts a real card into an economy, so it is an operator's
                // decision rather than mine.
                toml.string("collection.starter_set", "j25").trim().toLowerCase(Locale.ROOT),
                toml.string("collection.starter_product", "jumpstart").trim().toLowerCase(Locale.ROOT));

        Tables tables = new Tables(
                noted("table.max_tables_loaded",
                        clamped(toml.number("table.max_tables_loaded", 16), 1, 256,
                                "table.max_tables_loaded", notes), 16, notes),
                noted("table.max_cluster_tables",
                        clamped(toml.number("table.max_cluster_tables", TableCluster.MAX_TABLES),
                                1, TableCluster.MAX_TABLES, "table.max_cluster_tables", notes),
                        TableCluster.MAX_TABLES, notes),
                clamped(toml.number("table.max_cards_per_session", 1600), 100, 5_000,
                        "table.max_cards_per_session", notes));

        boolean anteWanted = toml.flag("ante.enabled", false);
        if (anteWanted && !collectionEnabled) {
            // Straight out of the brief, and not a preference: ante is players putting cards
            // up as property, and on a server where cards are not property there is nothing
            // to put up. Corrected rather than refused, so the server still starts.
            notes.add("ante.enabled needs modes.collection_enabled, so ante is off");
            anteWanted = false;
        }
        Ante ante = new Ante(
                noted("ante.enabled", anteWanted, false, notes),
                noted("ante.cards_per_player",
                        clamped(toml.number("ante.cards_per_player", 1), 1, Ante.MOST_PER_PLAYER,
                                "ante.cards_per_player", notes), 1, notes),
                noted("ante.exclusions",
                        exclusions(toml.strings("ante.exclusions", List.of("basic lands")), notes),
                        List.of("basic lands"), notes),
                noted("ante.allow_per_table_opt_out",
                        toml.flag("ante.allow_per_table_opt_out", true), true, notes));

        Events events = new Events(
                noted("events.host_cooldown_minutes",
                        clamped(toml.number("events.host_cooldown_minutes", 0), 0, 1440,
                                "events.host_cooldown_minutes", notes), 0, notes),
                noted("events.rated_min_players",
                        clamped(toml.number("events.rated_min_players", 6), 2, 64,
                                "events.rated_min_players", notes), 6, notes));

        Cards cards = new Cards(toml.flag("cards.bulk_data", true));

        for (String unknown : toml.unknownKeys(knownKeys())) {
            notes.add("'" + unknown + "' is not a setting this version knows about");
        }
        return new GatheringConfig(
                new Modes(importEnabled, collectionEnabled, replays),
                importing, collecting, tables, ante, events, cards,
                notes);
    }

    /** Whether this player may turn a decklist into a deck out of nothing. */
    public boolean mayImport(boolean isOperator) {
        return modes.importEnabled() && (importing.allowAllPlayers() || isOperator);
    }

    /**
     * Who may watch a game back, saying so where the word written is not one of the answers.
     * <p>An owner who wrote "disabled" got every game recorded and was told nothing. This is a
     * setting about what is kept of people, so the guess is never a wider one than the default.
     */
    private static Replays replays(String written, List<String> notes) {
        Replays asked = Replays.named(written).orElse(null);
        if (asked == null) {
            notes.add("modes.replays is \"" + written + "\", which is not \"participants\", \"public\" or \"off\", so"
                    + " games are kept for the people who played them.");
            return Replays.PARTICIPANTS;
        }
        return asked;
    }

    /**
     * The loot sources a file asked for, keeping only ones that are a place in the world.
     * <p>A name nobody knows is dropped and said out loud. Silently keeping it would be a
     * server owner who believes packs come out of somewhere they never come out of, and this
     * is exactly the list a typo is easiest to make in.
     */
    private static List<String> lootSources(List<String> asked, List<String> notes) {
        List<String> kept = new ArrayList<>();
        for (String named : asked) {
            LootSource source = LootSource.named(named).orElse(null);
            if (source == null) {
                notes.add("collection.pack_loot_sources lists '" + named
                        + "', which is not somewhere packs can be found. Packs turn up in "
                        + String.join(", ", DEFAULT_LOOT_SOURCES) + ".");
            } else if (!kept.contains(source.configName())) {
                kept.add(source.configName());
            }
        }
        return List.copyOf(kept);
    }

    /**
     * Which sets packs may be found from, keeping only what means something.
     * <p>Four shapes: {@code "all"} for everything ever sold in a booster, {@code "current"}
     * for whatever is out now, {@code "recent"} for the last few releases, and a set code for
     * exactly that set. A seasonal server names the set it is about; an era server names the
     * block it lives in; a server that says nothing gets all of them.
     * <p>Anything else is dropped and said out loud. A set code with a typo in it is a set
     * that never drops anything, and finding that out from an empty chest is no way to find
     * it out.
     */
    private static List<String> lootSets(List<String> asked, List<String> notes) {
        List<String> kept = new ArrayList<>();
        for (String named : asked) {
            String wanted = named == null ? "" : named.trim().toLowerCase(Locale.ROOT);
            if (wanted.equals(LOOT_SETS_CURRENT) || wanted.equals(LOOT_SETS_RECENT)
                    || wanted.equals(LOOT_SETS_ALL)) {
                if (!kept.contains(wanted)) {
                    kept.add(wanted);
                }
                continue;
            }
            String code = dev.gathering.core.card.SetCode.of(wanted).orElse(null);
            if (code == null) {
                notes.add("collection.loot_sets lists '" + named + "', which is not a set code "
                        + "and not \"" + LOOT_SETS_CURRENT + "\", \"" + LOOT_SETS_RECENT
                        + "\" or \"" + LOOT_SETS_ALL + "\".");
            } else if (!kept.contains(code)) {
                kept.add(code);
            }
        }
        if (kept.isEmpty() && !asked.isEmpty()) {
            notes.add("collection.loot_sets named nothing this understands, so packs come from "
                    + "every set.");
            return DEFAULT_LOOT_SETS;
        }
        return List.copyOf(kept);
    }

    /**
     * The ante exclusions, complaining about any word the rule does not know.
     * <p>{@link dev.gathering.core.ante.AnteExclusions} has always named the words it could
     * not use, and nothing has ever listened: the reading was done again at every stake, where
     * only the categories were taken and the notes were dropped on the floor. So a server that
     * wrote "basic land" instead of "basic lands" protected nothing, was told nothing, and
     * found out when somebody's Island went into the pot.
     * <p>Read here as well, at load, so the complaint arrives with all the others - in the
     * log, and in what the settings command reads back - rather than nowhere.
     */
    private static List<String> exclusions(List<String> written, List<String> notes) {
        notes.addAll(dev.gathering.core.ante.AnteExclusions.of(written).notes());
        return List.copyOf(written);
    }

    /**
     * A value, and a note if changing it will not have changed anything.
     * <p>Compared against the default rather than against whether the file mentions it,
     * because the file this mod writes mentions every setting - so "is it in the file" would
     * mean a fresh server reporting a dozen things it has not been asked to do.
     */
    private static <T> T noted(String path, T value, T fallback, List<String> notes) {
        String missing = NOT_BUILT_YET.get(path);
        if (missing != null && !java.util.Objects.equals(value, fallback)) {
            notes.add("'" + path + "' is set, but " + missing + " is not built yet");
        }
        return value;
    }

    private static int clamped(int value, int least, int most, String path, List<String> notes) {
        if (value < least) {
            notes.add(path + " was " + value + ", which is below " + least + "; using " + least);
            return least;
        }
        if (value > most) {
            notes.add(path + " was " + value + ", which is above " + most + "; using " + most);
            return most;
        }
        return value;
    }

    /**
     * The file a server gets on its first start.
     * <p>Every setting written out at its default with the sentence explaining it, because a
     * config file whose options you have to find in a wiki is a config file nobody changes.
     */
    public static String defaultFileText() {
        return """
                # Gathering server settings.
                #
                # Two master switches decide what this server is.
                #
                # As it ships: collecting is on and importing is an operator's tool. Cards are
                # things you find, open, buy and trade, and nobody types a deck into existence
                # - which is what makes a pack worth opening. Operators can still import, for
                # testing, for running an event, or for handing somebody a deck.
                #
                # For a pure play server - everybody brings their own decklist, no economy -
                # set allow_all_players to true, and collection_enabled to false if you would
                # rather not have packs about at all.
                #
                # Delete this file to get it back with the defaults.
                #
                # Which version of these settings this file was written for. A default that changes
                # afterwards is brought up to date here, but only where the value is still the old
                # default - anything set on purpose is left exactly as it is.

                [settings]
                version = %SETTINGS_VERSION%

                [modes]
                import_enabled = true
                collection_enabled = true
                # Who may watch a casual game back, hidden information and all: participants
                # (only the people who played it), public, or off. A replay shows every hand and
                # the library in order, which nobody at the table could see. A tournament's
                # matches are public once the tournament is over, whichever of the first two
                # this is; off keeps nothing.
                replays = "participants"

                [import]
                # true lets every player import a decklist. false keeps it to operators, which
                # is the default, because a deck out of nothing beside a deck out of packs
                # makes the packs pointless.
                allow_all_players = false
                # Informational only. The mod never enforces a format during play; a deck check
                # before a formatted game is offered, and that is the whole of it.
                formats = ["commander"]

                [collection]
                # Collecting is built: packs are found and sold, opened, collected, drafted
                # and traded. Where a setting still describes where this is going rather than
                # where it is, changing it says so in the log rather than doing nothing
                # quietly.
                #
                # Where sealed product turns up: any of "structures", "mobs", "fishing",
                # "archaeology". Needs collection_enabled.
                #
                # An ordinary booster is common. About half the loot chests in the world hold
                # one, almost every chest at the end of something does, and a mob a player
                # killed drops one about once in a hundred and fifty - call it seven boosters
                # in an hour of exploring. What stays rare is which booster: a collector pack,
                # a box topper or a promo is under one in two hundred out of an ordinary chest
                # and about one in ten out of an end city, a bastion or an ancient city.
                #
                # "mobs" only pays for a kill a player had a hand in, and only ever pays an
                # ordinary booster - never a Mana Coin. A mob farm makes commons and buys
                # nothing.
                #
                # Mana Coins are found here too, in chests and nowhere else: one ordinary chest
                # in two holds one, and one chest worth an expedition in two holds one or two.
                # Mixed through an hour of exploring it comes to six or seven, against a booster
                # costing one below.
                # Coins follow "structures": a server that turns that source off finds none.
                pack_loot_sources = ["structures", "mobs", "fishing", "archaeology"]
                # Which sets those packs are from. "all" is every set anything was ever sold
                # for - expansions, Masters sets, Commander decks, Jumpstart - and is the default, "current" is whatever is out now, "recent" is the last few
                # releases, and a set code is exactly that set - so a seasonal server names its
                # set and an era server names its block. They combine: ["mh3", "current"] is one
                # set plus whatever is new. Drawing from every set costs one list of every set
                # at start, not a file per set.
                loot_sets = ["all"]
                # How far back "recent" reaches. Twelve is about three years of Magic.
                loot_recent_sets = 12
                # A card-shop villager sells sealed product only, never single cards. Anything
                # bigger than a booster - a display box, a Commander deck, a case - is sold and
                # never found, and how far up a shopkeeper stocks depends on their level.
                sealed_store_enabled = true
                # What the shop takes. The Mana Coin is found in chests while exploring and
                # cannot be made or farmed, which is the point: emeralds come out of a trading
                # hall by the stack, and a shop that took them was a shop you never had to
                # leave the village for. Name any item here to price in something else -
                # "minecraft:emerald" is the old behavior.
                sealed_price_item = "gathering:mana_coin"
                # And what to take for the dear things. A trade holds two stacks of sixty-four,
                # so a case is paid for in blocks and change rather than not at all. There is
                # no block of Mana Coins, so naming the coin again with a worth of one means a
                # dear thing is two piles of coins, and nothing costs more than the hundred and
                # twenty-eight those hold. A server that wants cases at their full price names a real block
                # here, say "minecraft:emerald_block" with a worth of 9.
                sealed_price_block = "gathering:mana_coin"
                sealed_price_block_worth = 1
                # What one booster costs, in the loose item. Everything else follows from what
                # is inside it: a box of thirty costs thirty, a Commander deck costs what its
                # hundred cards would. No real-world price is used anywhere, ever.
                sealed_price_booster = 1
                # How often the shelf turns over, in hours of a running server. Every card shop
                # in the world stocks the same thing at the same time and moves on together, so
                # what is on the counter after lunch is not what was there before it. Four hours
                # meant a session saw one shelf and never watched it move, which read as a shop
                # whose stock never changed at all.
                sealed_rotation_hours = 1
                # How often a card shop turns up among a village's buildings, weighed against
                # the eighty-seven the plains pool already holds. Sixty builds one in most
                # villages of every biome, which is what "villages have a card shop" should
                # mean; at eight, and at twenty, it was a shop you went looking for. 64 is the
                # most, and zero builds none, for a server placing its own.
                village_shop_weight = 60
                # What "current" means in loot_sets above, and nothing else: it does not limit
                # what is found or sold unless loot_sets names "current". "auto" asks Scryfall
                # for the newest release, so a server left alone stays current; a set code
                # pins it where it is.
                current_set = "auto"
                booster_model = "play"
                # The two boosters a player is given the first time they finish the lesson.
                # An empty starter_set turns the gift off.
                starter_set = "j25"
                starter_product = "jumpstart"

                [table]
                # The first two are not enforced yet; the counts here are what they will be
                # enforced at. Counted in clusters, not in blocks.
                max_tables_loaded = 16
                max_cluster_tables = 4
                # As many cards as one game may hold, tokens included. Past it no more tokens or
                # copies can be made; everything already there plays on.
                max_cards_per_session = 1600

                [ante]
                # Playing for keeps: a card out of each deck goes face up in the middle, and the
                # winner takes the pot. Needs collection_enabled, and every player at the table is
                # asked before a game with it on starts - one no and the game is played for
                # nothing instead, unless allow_per_table_opt_out is off.
                # exclusions names what may never be staked. The words it knows are
                # "basic lands", "lands", "rares", "mythics" and "foils"; anything else is
                # reported in the log at startup and protects nothing.
                enabled = false
                cards_per_player = 1
                exclusions = ["basic lands"]
                allow_per_table_opt_out = true

                [events]
                # Tournaments any player can host, one at each Scorekeeper's Desk. A host may run
                # several at once, at different desks, and waits this many minutes after hosting
                # one before creating another.
                # A finished tournament moves ratings only with at least rated_min_players players.
                host_cooldown_minutes = 0
                rated_min_players = 6

                [cards]
                # Keep a copy of Scryfall's card file on this server and look cards up in it, asking
                # Scryfall itself only for cards newer than the copy. Costs about two hundred megabytes
                # of disk while it downloads and a hundred and ten after, and a minute or two the
                # first time the server starts; the copy is checked once a day. false looks every card
                # up one request at a time. Read at start.
                bulk_data = true
                """.replace("%SETTINGS_VERSION%", String.valueOf(SettingsUpgrade.VERSION));
    }
}
