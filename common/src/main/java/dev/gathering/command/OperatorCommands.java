package dev.gathering.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import dev.gathering.block.CollectionBlockEntity;
import dev.gathering.core.card.SetRelease;
import dev.gathering.server.CardStories;
import dev.gathering.server.CollectionKeys;
import dev.gathering.server.Owed;
import dev.gathering.server.PackGrant;
import dev.gathering.server.StarterBoosters;
import dev.gathering.service.CardDataService;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.phys.BlockHitResult;

/**
 * What an operator needs to put something right for one player: whose a collection is, what somebody is
 * owed, and a starter that went wrong.
 * <p>Each of these could be done before by stopping the server and editing a file, or not at all. A
 * collection whose owner has left for good was the worst of them - locked by default, with nobody left who
 * could open it, and breaking it the only way in.
 */
final class OperatorCommands {

    /** How far off a collection can be looked at and still be the one that is meant. */
    private static final double REACH = 6.0d;

    private OperatorCommands() {
    }

    /** Whether this source runs the server, or is the server. */
    private static boolean isOperator(CommandSourceStack source) {
        return source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    // ------------------------------------------------------------------ a collection's owner

    /** {@code /gathering collection owner [player]}, about the collection being looked at. */
    static LiteralArgumentBuilder<CommandSourceStack> collection() {
        return Commands.literal("collection")
                .requires(OperatorCommands::isOperator)
                .then(Commands.literal("owner")
                        .executes(context -> sayWhose(context.getSource()))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> makeItTheirs(context.getSource(),
                                        EntityArgument.getPlayer(context, "player")))));
    }

    private static CollectionBlockEntity lookedAt(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (player.pick(REACH, 0.0f, false) instanceof BlockHitResult hit
                && player.level().getBlockEntity(hit.getBlockPos()) instanceof CollectionBlockEntity collection) {
            return collection;
        }
        source.sendFailure(Component.translatable("message.gathering.collection_look_at_one"));
        return null;
    }

    private static int sayWhose(CommandSourceStack source) throws CommandSyntaxException {
        CollectionBlockEntity collection = lookedAt(source);
        if (collection == null) {
            return 0;
        }
        UUID owner = collection.rights().owner();
        source.sendSuccess(() -> owner == null
                ? Component.translatable("message.gathering.collection_nobodys")
                : Component.translatable("message.gathering.collection_belongs_to",
                        CollectionKeys.nameOf(source.getServer(), owner)), false);
        return 1;
    }

    /**
     * Hands somebody else's collection over.
     * <p>To a player who is here, rather than to a name: whoever is given a cabinet of cards should be
     * somebody who can be asked whether they want it.
     */
    private static int makeItTheirs(CommandSourceStack source, ServerPlayer to) throws CommandSyntaxException {
        CollectionBlockEntity collection = lookedAt(source);
        if (collection == null) {
            return 0;
        }
        if (collection.rights().isOwner(to.getUUID())) {
            source.sendFailure(Component.translatable("message.gathering.collection_already_theirs",
                    to.getGameProfile().name()));
            return 0;
        }
        collection.setRights(collection.rights().ownedNowBy(to.getUUID()));
        source.sendSuccess(() -> Component.translatable("message.gathering.collection_handed_over",
                to.getGameProfile().name()), true);
        return 1;
    }

    // ------------------------------------------------------------------ what somebody is owed

    /** {@code /gathering owed <player>}: how much is waiting for them, handing over whatever can be. */
    static LiteralArgumentBuilder<CommandSourceStack> owed() {
        return Commands.literal("owed")
                .requires(OperatorCommands::isOperator)
                .then(Commands.argument("player", EntityArgument.player())
                        .executes(context -> payWhatIsOwed(context.getSource(),
                                EntityArgument.getPlayer(context, "player"))));
    }

    /**
     * Tries again now, rather than the next time they join.
     * <p>What is owed is handed over on joining, so the answer to "where are my cards" used to be to leave
     * and come back, and to know that. Anything still waiting afterwards is said as a number.
     */
    private static int payWhatIsOwed(CommandSourceStack source, ServerPlayer player) {
        int before = Owed.waitingFor(player.getUUID());
        if (before == 0) {
            source.sendSuccess(() -> Component.translatable("message.gathering.owed_nothing",
                    player.getGameProfile().name()), false);
            return 0;
        }
        Owed.deliver(player);
        int after = Owed.waitingFor(player.getUUID());
        source.sendSuccess(() -> Component.translatable("message.gathering.owed_paid",
                player.getGameProfile().name(), before - after, after), true);
        return before - after;
    }

    // ------------------------------------------------------------------ the starter boosters

    /** {@code /gathering starter reset <player>}: lets somebody have their two boosters again. */
    static LiteralArgumentBuilder<CommandSourceStack> starter() {
        return Commands.literal("starter")
                .requires(OperatorCommands::isOperator)
                .then(Commands.literal("reset")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> resetStarter(context.getSource(),
                                        EntityArgument.getPlayer(context, "player")))));
    }

    private static int resetStarter(CommandSourceStack source, ServerPlayer player) {
        String name = player.getGameProfile().name();
        if (!StarterBoosters.alreadyHad(player.getUUID())) {
            source.sendFailure(Component.translatable("message.gathering.starter_not_had", name));
            return 0;
        }
        if (!StarterBoosters.forget(player.getUUID())) {
            source.sendFailure(Component.translatable("message.gathering.starter_not_reset", name));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("message.gathering.starter_reset", name), true);
        return 1;
    }

    // ------------------------------------------------------------------ a pack

    /** {@code /gathering pack give <set> [kind] [player]}. */
    static LiteralArgumentBuilder<CommandSourceStack> givePack() {
        return Commands.literal("give")
                .then(Commands.argument("set", StringArgumentType.word())
                        .suggests(OperatorCommands::suggestSets)
                        .executes(context -> givePack(context, "", context.getSource().getPlayerOrException()))
                        .then(Commands.argument("kind", StringArgumentType.word())
                                .executes(context -> givePack(context, StringArgumentType.getString(context, "kind"),
                                        context.getSource().getPlayerOrException()))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(context -> givePack(context,
                                                StringArgumentType.getString(context, "kind"),
                                                EntityArgument.getPlayer(context, "player"))))));
    }

    /** One sealed pack in somebody's hand, of a product the set really sold. */
    private static int givePack(CommandContext<CommandSourceStack> context, String kind, ServerPlayer to) {
        CommandSourceStack source = context.getSource();
        PackGrant.give(to, StringArgumentType.getString(context, "set"), kind,
                CardStories.spawnedBy(source, "pack give"),
                source.getEntity() == to ? to::sendSystemMessage : source::sendSystemMessage);
        return 1;
    }

    /**
     * The sets this server knows of, by code, with each set's name beside it.
     * <p>Off the list if it is here and nothing at all if it is not: a key pressed in the chat box is no
     * reason to go and download one.
     */
    static CompletableFuture<Suggestions> suggestSets(
            CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {
        Map<String, SetRelease> sets = CardDataService.active().map(CardDataService::knownSets).orElse(null);
        if (sets == null) {
            return builder.buildFuture();
        }
        return SharedSuggestionProvider.suggest(sets.values(), builder, SetRelease::code,
                set -> Component.literal(set.name() == null ? set.code() : set.name()));
    }
}
