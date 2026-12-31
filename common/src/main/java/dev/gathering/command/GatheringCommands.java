package dev.gathering.command;

import net.minecraft.server.permissions.Permissions;
import dev.gathering.network.Sending;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.gathering.network.OpenImportScreenPayload;
import dev.gathering.server.CardGrant;
import dev.gathering.server.DecklistImport;
import dev.gathering.server.PackCoverage;
import dev.gathering.server.PackGrant;
import dev.gathering.server.PackOpening;
import dev.gathering.service.CardDataService;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * The mod's commands, built once here and registered by whichever loader is running.
 * <p>Import is a command rather than a client keybind so it is discoverable, and so a
 * server that has import switched off can simply not grant it - a keybind would work
 * whether the server allowed importing or not.
 */
public final class GatheringCommands {

    private GatheringCommands() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> root() {
        return Commands.literal("gathering")
                .then(EventCommands.events())
                .then(Commands.literal("import")
                        .executes(context -> openImportScreen(context.getSource()))
                        .then(Commands.argument("decklist", StringArgumentType.greedyString())
                                .executes(context -> importInline(
                                        context.getSource(),
                                        StringArgumentType.getString(context, "decklist")))))
                // A single card in hand: the only way to hold one, and therefore the only way
                // to read one, until tables exist to deal them out.
                .then(Commands.literal("card")
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(context -> giveCard(
                                        context.getSource(),
                                        StringArgumentType.getString(context, "name"),
                                        false))))
                .then(Commands.literal("foil")
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(context -> giveCard(
                                        context.getSource(),
                                        StringArgumentType.getString(context, "name"),
                                        true))))
                // Sealed product from nothing is an admin grant, not a way to collect: the
                // loot and the shop are how a player comes by it. Three things worth doing
                // with a pack from a console, so they are named rather than guessed between.
                .then(Commands.literal("pack")
                        .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                        .then(Commands.literal("open")
                                .then(Commands.argument("set", StringArgumentType.word())
                                        .executes(context -> openPack(
                                                context.getSource(),
                                                StringArgumentType.getString(context, "set"),
                                                ""))
                                        .then(Commands.argument("kind", StringArgumentType.word())
                                                .executes(context -> openPack(
                                                        context.getSource(),
                                                        StringArgumentType.getString(context, "set"),
                                                        StringArgumentType.getString(context, "kind"))))))
                        .then(Commands.literal("give")
                                .then(Commands.argument("set", StringArgumentType.word())
                                        .executes(context -> givePack(
                                                context.getSource(),
                                                StringArgumentType.getString(context, "set"),
                                                ""))
                                        .then(Commands.argument("kind", StringArgumentType.word())
                                                .executes(context -> givePack(
                                                        context.getSource(),
                                                        StringArgumentType.getString(context, "set"),
                                                        StringArgumentType.getString(context, "kind"))))))
                        .then(Commands.literal("list")
                                .then(Commands.argument("set", StringArgumentType.word())
                                        .executes(context -> listProducts(
                                                context.getSource(),
                                                StringArgumentType.getString(context, "set"))))))
                // Whether a set's own packs can produce all of it. Answered whether or not
                // collecting is turned on, because "would this set be complete if I enabled
                // it" is the question you ask before enabling it.
                .then(Commands.literal("coverage")
                        .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                        // With no set: the whole server, which is the number the Archive Pack
                        // is built out of. "How many cards can nobody here ever get" is the
                        // question the auditor exists to answer, and it had no way to be
                        // asked - only one set at a time.
                        .executes(context -> reportTheArchive(context.getSource()))
                        .then(Commands.argument("set", StringArgumentType.word())
                                .executes(context -> auditSet(
                                        context.getSource(),
                                        StringArgumentType.getString(context, "set")))))
                // Every setting, readable by anybody and changeable by whoever runs the
                // server. Settings used to need a restart, which meant nobody could try
                // limited play without shutting the server down to turn collecting on.
                .then(Commands.literal("config")
                        .executes(context -> listSettings(context.getSource()))
                        .then(Commands.argument("setting", StringArgumentType.word())
                                .suggests((context, builder) -> {
                                    for (String name : dev.gathering.server.Settings.names()) {
                                        builder.suggest(name);
                                    }
                                    return builder.buildFuture();
                                })
                                .executes(context -> showSetting(
                                        context.getSource(),
                                        StringArgumentType.getString(context, "setting")))
                                .then(Commands.argument("value", StringArgumentType.greedyString())
                                        .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                                        .executes(context -> setSetting(
                                                context.getSource(),
                                                StringArgumentType.getString(context, "setting"),
                                                StringArgumentType.getString(context, "value"))))))
                // What a pack has defined, and handing one over. A pack decides when a
                // reward happens with the advancements, loot tables and recipes the game
                // already has; this is only the "what", called by name. See Rewards.
                .then(Commands.literal("rewards")
                        .executes(context -> listRewards(context.getSource()))
                        .then(Commands.literal("reload")
                                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                                .executes(context -> reloadRewards(context.getSource()))))
                .then(Commands.literal("grant")
                        .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                        .then(Commands.argument("reward", StringArgumentType.word())
                                .suggests((context, builder) -> {
                                    for (String id : dev.gathering.service.Rewards.all().keySet()) {
                                        builder.suggest(id);
                                    }
                                    return builder.buildFuture();
                                })
                                .then(Commands.argument("player",
                                                net.minecraft.commands.arguments.EntityArgument.player())
                                        .executes(context -> grantReward(
                                                context.getSource(),
                                                StringArgumentType.getString(context, "reward"),
                                                net.minecraft.commands.arguments.EntityArgument
                                                        .getPlayer(context, "player"))))))
                // The three ways people actually run this, as a starting point rather than a
                // mode. Shown before it is applied, because twenty-four settings changing at
                // once is exactly the kind of thing somebody wants to read first - and undone
                // by one command, because the answer to "what did that do" should not be
                // "work it out from the file".
                .then(Commands.literal("profile")
                        .executes(context -> listProfiles(context.getSource()))
                        .then(Commands.literal("restore")
                                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                                .executes(context -> restoreProfile(context.getSource())))
                        .then(Commands.argument("profile", StringArgumentType.word())
                                .suggests((context, builder) -> {
                                    for (dev.gathering.core.config.ConfigProfile profile
                                            : dev.gathering.core.config.ConfigProfile.all()) {
                                        builder.suggest(profile.id());
                                    }
                                    return builder.buildFuture();
                                })
                                .executes(context -> showProfile(
                                        context.getSource(),
                                        StringArgumentType.getString(context, "profile")))
                                .then(Commands.literal("apply")
                                        .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                                        .executes(context -> applyProfile(
                                                context.getSource(),
                                                StringArgumentType.getString(context, "profile"))))))
                // What the server lends, and re-reading the folder without a restart. An
                // admin who has just written a decklist should not have to bounce the server
                // to lend it: for the one feature whose whole point is a new player's first
                // minute, that is a poor trade.
                .then(Commands.literal("loaners")
                        .executes(context -> listLoaners(context.getSource()))
                        .then(Commands.literal("reload")
                                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                                .executes(context -> reloadLoaners(context.getSource()))))
                // Watching a game back. A command rather than a block, because the game it is
                // about is over and the table it was played on may well have been broken up
                // since - and because a player who wants last night's game does not want to
                // walk to where it happened first.
                .then(Commands.literal("replay")
                        .executes(context -> listReplays(context.getSource())))
                // Ending a game is a command rather than a click, because it cannot be undone
                // and a table is a thing people lean on.
                .then(Commands.literal("table")
                        .then(Commands.literal("end")
                                .executes(context -> endSession(context.getSource())))
                        // What the server thinks is happening at the table you are looking
                        // at. Every line of it is something the clients at that table already
                        // hold, so it needs no permission - and "it does not work" is a
                        // sentence anybody might have to say.
                        .then(Commands.literal("info")
                                .executes(context -> reportTable(context.getSource())))
                        // A board with a real game's worth of cards on it, in one command.
                        // How a crowded table reads is a question that used to cost forty
                        // clicks to ask.
                        .then(Commands.literal("fill")
                                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                                .executes(context -> fillTable(context.getSource(), 12))
                                .then(Commands.argument("cards",
                                                com.mojang.brigadier.arguments.IntegerArgumentType
                                                        .integer(1, dev.gathering.server.TableReport.MOST_AT_ONCE))
                                        .executes(context -> fillTable(
                                                context.getSource(),
                                                com.mojang.brigadier.arguments.IntegerArgumentType
                                                        .getInteger(context, "cards"))))));
    }

    /**
     * Sends the finished games to whoever asked, which opens the list on their client.
     * <p>No permission, because the list is filtered: each player is sent only the games they
     * may watch - their own casual games, and the matches of tournaments that are over. See
     * {@link dev.gathering.server.ReplayWatch#mayWatch}.
     */
    private static int listReplays(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.translatable("message.gathering.player_only"));
            return 0;
        }
        if (!dev.gathering.server.ReplayWatch.keeping()) {
            source.sendFailure(Component.translatable("message.gathering.replays_off"));
            return 0;
        }
        dev.gathering.server.ReplayWatch.sendList(player);
        return 1;
    }

    /** Every setting and what it is currently set to. */
    private static int listRewards(CommandSourceStack source) {
        var all = dev.gathering.service.Rewards.all();
        source.sendSuccess(() -> Component.translatable(
                "message.gathering.rewards_count", all.size()), false);
        all.forEach((id, reward) -> source.sendSuccess(() -> Component.literal(
                "  " + id + " = " + reward.count() + " x " + reward.set() + "/" + reward.product()
                        + reward.color().map(color -> "/" + color).orElse("")
                        + (reward.requiredMods().isEmpty()
                                ? ""
                                : " (needs " + String.join(", ", reward.requiredMods()) + ")")),
                false));
        // The reasons a file would not load, to operators only. They are read off the disk and
        // an IOException's message is usually the absolute path on the server, which is
        // nothing a player standing in the world needs and something a host may not want read.
        java.util.List<String> problems = dev.gathering.service.Rewards.problems();
        if (!problems.isEmpty() && source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
            for (String problem : problems) {
                source.sendSuccess(() -> Component.literal("  ! " + problem), false);
            }
        }
        return all.size();
    }

    private static int reloadRewards(CommandSourceStack source) {
        int loaded = dev.gathering.service.Rewards.reload();
        for (String problem : dev.gathering.service.Rewards.problems()) {
            source.sendFailure(Component.literal("  " + problem));
        }
        source.sendSuccess(() -> Component.translatable(
                "message.gathering.rewards_reloaded", loaded), true);
        return loaded;
    }

    /**
     * Hands one reward to one player.
     * <p>The whole of what a pack author wires their own trigger to. A reward whose mods are
     * not installed is refused rather than granted as something else - a pack that ships a
     * boss reward for a mod nobody has should give nothing, not a plain pack.
     */
    private static int grantReward(
            CommandSourceStack source, String id, net.minecraft.server.level.ServerPlayer to) {
        var reward = dev.gathering.service.Rewards.find(id).orElse(null);
        if (reward == null) {
            source.sendFailure(Component.translatable("message.gathering.rewards_unknown", id));
            return 0;
        }
        net.minecraft.world.item.ItemStack pack = dev.gathering.item.PackItem.of(
                new dev.gathering.item.PackComponent(reward.set(), reward.product(),
                        reward.color().orElse("")));
        if (pack.isEmpty()) {
            source.sendFailure(Component.translatable("message.gathering.rewards_unknown", id));
            return 0;
        }
        // Stamped when a person typed it. A reward run by the game's own machinery - an
        // advancement's function, a command block - is the server handing out what it was built
        // to, and a card from it is found rather than conjured.
        if (source.getEntity() instanceof net.minecraft.server.level.ServerPlayer) {
            dev.gathering.server.CardStories.rememberOnPack(pack,
                    dev.gathering.server.CardStories.spawnedBy(source, "rewards grant"));
        }
        for (int given = 0; given < reward.count(); given++) {
            dev.gathering.server.Handing.give(to, pack.copy());
        }
        source.sendSuccess(() -> Component.translatable("message.gathering.rewards_granted",
                reward.count(), id, to.getDisplayName()), true);
        return reward.count();
    }

    private static int listProfiles(CommandSourceStack source) {
        java.util.List<dev.gathering.core.config.ConfigProfile> all =
                dev.gathering.core.config.ConfigProfile.all();
        source.sendSuccess(() -> Component.translatable("message.gathering.profile_list"), false);
        for (dev.gathering.core.config.ConfigProfile profile : all) {
            source.sendSuccess(() -> Component.literal("  " + profile.id() + " - ")
                    .append(Component.translatable(profile.aboutKey())), false);
        }
        return all.size();
    }

    /**
     * What a profile would change, before it changes anything.
     * <p>Every setting it names, with what the server says now beside it, and the ones that
     * would actually move marked. Twenty-four settings changing at once is the kind of thing
     * somebody should be able to read first.
     */
    private static int showProfile(CommandSourceStack source, String id) {
        dev.gathering.core.config.ConfigProfile profile =
                dev.gathering.core.config.ConfigProfile.byId(id).orElse(null);
        if (profile == null) {
            source.sendFailure(Component.translatable("message.gathering.profile_unknown", id));
            return 0;
        }
        java.util.List<dev.gathering.core.config.ConfigProfile.Change> diff =
                profile.diff(dev.gathering.server.Settings::valueOf);
        long moving = diff.stream()
                .filter(dev.gathering.core.config.ConfigProfile.Change::matters).count();
        source.sendSuccess(() -> Component.translatable(
                "message.gathering.profile_would", profile.id(), moving, diff.size()), false);
        for (dev.gathering.core.config.ConfigProfile.Change change : diff) {
            source.sendSuccess(() -> Component.literal(change.matters()
                    ? "  " + change.path() + ": " + change.from() + " -> " + change.to()
                    : "  " + change.path() + " = " + change.to() + " (already)"), false);
        }
        return diff.size();
    }

    private static int applyProfile(CommandSourceStack source, String id) {
        dev.gathering.core.config.ConfigProfile profile =
                dev.gathering.core.config.ConfigProfile.byId(id).orElse(null);
        if (profile == null) {
            source.sendFailure(Component.translatable("message.gathering.profile_unknown", id));
            return 0;
        }
        dev.gathering.service.ConfigProfiles.Applied applied =
                dev.gathering.service.ConfigProfiles.apply(
                        dev.gathering.platform.Platform.get(), profile);
        for (String refusal : applied.refused()) {
            source.sendFailure(Component.literal("  " + refusal));
        }
        source.sendSuccess(() -> Component.translatable(
                "message.gathering.profile_applied", profile.id(),
                profile.settings().size() - applied.refused().size(),
                profile.settings().size()), true);
        dev.gathering.server.Settings.rewarm();
        return applied.clean() ? 1 : 0;
    }

    private static int restoreProfile(CommandSourceStack source) {
        String back = dev.gathering.service.ConfigProfiles.restorePoint().orElse(null);
        if (back == null) {
            source.sendFailure(Component.translatable("message.gathering.profile_nothing_to_undo"));
            return 0;
        }
        String problem = dev.gathering.service.ConfigProfiles.restore(
                dev.gathering.platform.Platform.get(), back);
        if (problem != null) {
            source.sendFailure(Component.literal(problem));
            return 0;
        }
        dev.gathering.server.Settings.rewarm();
        source.sendSuccess(() ->
                Component.translatable("message.gathering.profile_restored"), true);
        return 1;
    }

    private static int listSettings(CommandSourceStack source) {
        java.util.List<String> names = dev.gathering.server.Settings.names();
        source.sendSuccess(() -> Component.translatable(
                "message.gathering.config_count", names.size()), false);
        for (String name : names) {
            source.sendSuccess(() -> Component.literal(
                    "  " + name + " = " + dev.gathering.server.Settings.valueOf(name)), false);
        }
        return names.size();
    }

    private static int showSetting(CommandSourceStack source, String name) {
        if (!dev.gathering.server.Settings.names().contains(name)) {
            source.sendFailure(Component.translatable("message.gathering.config_unknown", name));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(
                name + " = " + dev.gathering.server.Settings.valueOf(name)), false);
        return 1;
    }

    /**
     * Changes one, writes it to the file, and brings the server back into step with it.
     * <p>Announced to the whole server rather than to whoever typed it: what a server is for
     * is not a private setting, and somebody midway through opening a booster deserves to
     * know the rules changed underneath them.
     */
    private static int setSetting(CommandSourceStack source, String name, String value) {
        var changed = dev.gathering.server.Settings.set(name, value);
        if (!changed.worked()) {
            source.sendFailure(Component.literal(changed.problem()));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(
                "message.gathering.config_set", name,
                dev.gathering.server.Settings.valueOf(name)), true);
        for (String note : changed.notes()) {
            source.sendSuccess(() -> Component.literal("  " + note), false);
        }
        return 1;
    }

    /** What is on the shelf, for anybody: knowing what can be borrowed is not privileged. */
    private static int listLoaners(CommandSourceStack source) {
        java.util.List<String> names = dev.gathering.server.LoanerDecks.names();
        if (names.isEmpty()) {
            source.sendSuccess(
                    () -> Component.translatable("message.gathering.no_loaners"), false);
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(
                "message.gathering.loaners_are", names.size(), String.join(", ", names)), false);
        return names.size();
    }

    /**
     * Reads the folder again.
     * <p>Answers twice: once immediately, because resolving a shelf of decklists is a network
     * call and a command that said nothing until it finished would look like it had failed,
     * and once when the decks are actually on the shelf.
     */
    private static int reloadLoaners(CommandSourceStack source) {
        source.sendSuccess(
                () -> Component.translatable("message.gathering.loaners_reloading"), true);
        long run = dev.gathering.server.ServerRun.generation();
        net.minecraft.server.MinecraftServer server = source.getServer();
        dev.gathering.server.LoanerDecks.reload().whenComplete((lent, failure) ->
                dev.gathering.server.ServerRun.onTheServerThread(server, run, () -> {
                    if (failure != null) {
                        // Said, because the first answer promised a second one.
                        source.sendFailure(Component.translatable("message.gathering.loaners_not_reloaded"));
                        return;
                    }
                    source.sendSuccess(
                            () -> Component.translatable("message.gathering.loaners_reloaded", lent), true);
                }));
        return 1;
    }

    /**
     * Ends the game at the table the player is looking at.
     * <p>The table has to be named by pointing at it: a player standing in a shop full of
     * them should not be able to end the wrong game by typing.
     */
    private static int endSession(CommandSourceStack source)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        net.minecraft.world.phys.HitResult hit = player.pick(6.0d, 0.0f, false);
        if (!(hit instanceof net.minecraft.world.phys.BlockHitResult block)) {
            source.sendFailure(net.minecraft.network.chat.Component.translatable(
                    "message.gathering.session_no_table"));
            return 0;
        }

        net.minecraft.world.level.block.state.BlockState state =
                player.level().getBlockState(block.getBlockPos());
        if (!(state.getBlock() instanceof dev.gathering.block.TableBlock)) {
            source.sendFailure(net.minecraft.network.chat.Component.translatable(
                    "message.gathering.session_no_table"));
            return 0;
        }

        net.minecraft.core.BlockPos origin =
                dev.gathering.block.TableBlock.originOf(state, block.getBlockPos());
        // The seat this player actually holds. Falling back to seat zero meant anybody who
        // walked past a table could end the game on it, signed as whoever was sitting in the
        // first chair - a match nobody at it agreed to stop, and with ante on, a pot settled
        // by a stranger. Ending a game cannot be undone, which is why it is a command in the
        // first place; it should not also be a thing done to you by somebody else.
        dev.gathering.core.game.SeatId seat = dev.gathering.block.TableSessions
                .seatIdOf(player.level(), origin, player.getUUID())
                .orElse(null);
        if (seat == null) {
            // Operators keep the override, because clearing a stuck table is the reason a
            // server administrator would ever type this at a table they are not sitting at.
            if (!source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
                source.sendFailure(net.minecraft.network.chat.Component.translatable(
                        "message.gathering.session_not_your_table"));
                return 0;
            }
            seat = new dev.gathering.core.game.SeatId(0);
        }

        // A pot changes the answer. Ending a game hands every stake back, so a player about to
        // lose a game played for keeps could type this and keep their card. Conceding is how a
        // game for keeps ends early; clearing a stuck one is an operator's call.
        boolean potHeld = dev.gathering.block.TableSessions.anchorOf(player.level(), origin)
                .flatMap(anchor -> dev.gathering.block.TableBlock.entityAt(player.level(), anchor))
                .map(table -> !table.pot().isEmpty()).orElse(false);
        if (potHeld && !source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
            source.sendFailure(net.minecraft.network.chat.Component.translatable("message.gathering.ante_concede_instead"));
            return 0;
        }

        dev.gathering.block.TableSessions.Outcome outcome = dev.gathering.block.TableSessions.end(
                player.level(), origin, seat, "ended by " + player.getGameProfile().name());
        source.sendSuccess(() -> net.minecraft.network.chat.Component.translatable(
                outcome.messageKey()), true);
        return outcome == dev.gathering.block.TableSessions.Outcome.ENDED ? 1 : 0;
    }

    /**
     * Opens one booster of a set into the player's inventory.
     * <p>Says nothing here about whether the server allows it; that answer lives with the
     * opening, which is also where a pack item will ask.
     */
    private static int openPack(CommandSourceStack source, String set, String kind)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        PackOpening.openFor(source.getPlayerOrException(), set, kind, "", null, () -> { }, false,
                java.util.List.of(dev.gathering.server.CardStories.spawnedBy(source, "pack open")));
        return 1;
    }

    /** One sealed pack in the hand, of a product the set really sold. */
    private static int givePack(CommandSourceStack source, String set, String kind)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        PackGrant.give(source.getPlayerOrException(), set, kind,
                dev.gathering.server.CardStories.spawnedBy(source, "pack give"));
        return 1;
    }

    /** What a set was really sold as. */
    private static int listProducts(CommandSourceStack source, String set)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        PackGrant.list(source.getPlayerOrException(), set);
        return 1;
    }

    /**
     * How many sets an archive pack can be found for.
     * <p>Read off what the server worked out at start rather than audited here: what one set's
     * archive holds is worked out when one of its packs is opened, a search per set in its family.
     */
    private static int reportTheArchive(CommandSourceStack source) {
        int size = dev.gathering.server.Archive.size();
        source.sendSuccess(() -> Component.translatable(
                size == 0 ? "message.gathering.archive_none" : "message.gathering.archive_size",
                size), false);
        return size;
    }

    private static int auditSet(CommandSourceStack source, String set)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        PackCoverage.report(source.getPlayerOrException(), set);
        return 1;
    }

    private static int giveCard(CommandSourceStack source, String cardName, boolean foil)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        // The same rule /gathering pack states one screen up: product out of nothing is an
        // admin grant, not a way to collect. A single card is more of a grant than a sealed
        // pack, not less - it is the thing the packs exist to produce, chosen by name, with
        // no odds in the way - and it was the one path with nothing in front of it at all.
        //
        // Only where cards are property. A server with collecting switched off is a table
        // with a box of proxies next to it, and conjuring one there is the point rather than
        // a way round anything. Said out loud instead of hidden behind requires(), because a
        // command that vanishes teaches nobody why.
        if (dev.gathering.service.ServerSettings.get().modes().collectionEnabled()
                && !source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
            source.sendFailure(Component.translatable("message.gathering.card_is_a_grant"));
            return 0;
        }
        CardDataService service = CardDataService.active().orElse(null);
        if (service == null) {
            source.sendFailure(Component.translatable("message.gathering.pipeline_unavailable"));
            return 0;
        }
        // Stamped with who ran it, whether or not collecting is on: a proxy made while it is off
        // is still in the inventory when somebody switches it on. See HowItCame.SPAWNED.
        CardGrant.byName(player, service, cardName, foil,
                dev.gathering.server.CardStories.spawnedBy(source, foil ? "foil" : "card"));
        return 1;
    }

    private static int openImportScreen(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        String refusal = DecklistImport.whyNot(player);
        if (refusal != null) {
            source.sendFailure(Component.literal(refusal));
            return 0;
        }
        Sending.to(player, OpenImportScreenPayload.INSTANCE);
        return 1;
    }

    /** Reads the table back, one fact to a line, for whoever is standing in front of it. */
    private static int reportTable(CommandSourceStack source)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        net.minecraft.core.BlockPos origin =
                dev.gathering.server.TableReport.lookedAt(player).orElse(null);
        if (origin == null) {
            source.sendFailure(Component.translatable("message.gathering.session_no_table"));
            return 0;
        }
        java.util.List<String> lines =
                dev.gathering.server.TableReport.describe(player.level(), origin);
        for (String line : lines) {
            source.sendSuccess(() -> Component.literal(line), false);
        }
        return lines.size();
    }

    /** Plays cards off your own library onto your own mat, so a full board can be looked at. */
    private static int fillTable(CommandSourceStack source, int cards)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        net.minecraft.core.BlockPos origin =
                dev.gathering.server.TableReport.lookedAt(player).orElse(null);
        if (origin == null) {
            source.sendFailure(Component.translatable("message.gathering.session_no_table"));
            return 0;
        }
        dev.gathering.server.TableReport.Filled filled =
                dev.gathering.server.TableReport.fill(player.level(), origin, player, cards);
        if (!filled.worked()) {
            source.sendFailure(Component.literal(filled.problem()));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(
                "message.gathering.table_filled", filled.played()), true);
        return filled.played();
    }

    /**
     * The one-line form, for a single card or a quick test. A real decklist goes through the
     * screen, where newlines exist.
     */
    private static int importInline(CommandSourceStack source, String decklist)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        CardDataService service = CardDataService.active().orElse(null);
        if (service == null) {
            source.sendFailure(Component.translatable("message.gathering.pipeline_unavailable"));
            return 0;
        }
        String refused = DecklistImport.importFor(player, service, decklist);
        if (refused != null) {
            source.sendFailure(Component.literal(refused));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("message.gathering.import_started"), false);
        return 1;
    }
}
