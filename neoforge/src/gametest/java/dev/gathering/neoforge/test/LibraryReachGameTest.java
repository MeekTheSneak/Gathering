package dev.gathering.neoforge.test;

import dev.gathering.block.TableBlock;
import dev.gathering.block.TableClusters;
import dev.gathering.block.TablePart;
import dev.gathering.block.TableSeats;
import dev.gathering.block.TableSessions;
import dev.gathering.core.card.PaperStock;
import dev.gathering.core.format.FormatPresets;
import dev.gathering.core.game.CardInstanceId;
import dev.gathering.core.game.GameSession;
import dev.gathering.core.game.Placement;
import dev.gathering.core.game.SeatId;
import dev.gathering.core.game.Zone;
import dev.gathering.core.game.ZoneRef;
import dev.gathering.core.game.event.GameEvent;
import dev.gathering.core.game.persistence.EventCodec;
import dev.gathering.core.match.MatchRules;
import dev.gathering.item.GatheringContent;
import dev.gathering.network.TableActionPayload;
import dev.gathering.network.TableActionsPayload;
import dev.gathering.network.ToBottomAtRandomPayload;
import dev.gathering.server.RandomReturns;
import dev.gathering.server.TableActions;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;

/**
 * That a card in a library cannot be moved by a player who has not been shown it, by any of the doors a client has.
 * <p>What may be named is {@code LibraryReach}'s to say and its own tests' to check. This is that the doors ask it.
 */
public final class LibraryReachGameTest {

    private static final int CARDS = 10;

    private record Game(BlockPos table, ServerPlayer player, SeatId me, GameSession session) {

        List<CardInstanceId> library() {
            return List.copyOf(session.state().contents(me, Zone.LIBRARY));
        }

        List<CardInstanceId> hand() {
            return List.copyOf(session.state().contents(me, Zone.HAND));
        }

        GameEvent toHand(CardInstanceId card) {
            return new GameEvent.CardMoved(me, card, ZoneRef.of(me, Zone.HAND), Placement.TOP);
        }
    }

    /** A seated player with ten cards in their library, put there the way any card is. */
    private static Game game(GameTestHelper helper) {
        BlockPos table = helper.absolutePos(new BlockPos(1, 1, 1));
        for (TablePart part : TablePart.values()) {
            helper.getLevel().setBlock(part.offsetFrom(table),
                    GatheringContent.TABLE.get().defaultBlockState().setValue(TableBlock.PART, part), 3);
        }
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setPos(table.getX() + 0.5, table.getY(), table.getZ() + 0.5);
        var seat = TableClusters.at(helper.getLevel(), table).seats().getFirst();
        TableSeats.take(helper.getLevel(), table, seat.cell(), seat.side(), player.getUUID());
        TableSessions.start(helper.getLevel(), table, new MatchRules(FormatPresets.COMMANDER, 1));
        GameSession session = TableSessions.sessionAt(helper.getLevel(), table).orElseThrow();
        SeatId me = TableSessions.seatIdOf(helper.getLevel(), table, player.getUUID()).orElseThrow();
        for (int card = 0; card < CARDS; card++) {
            session.submit(new GameEvent.PaperCardCreated(me, me, PaperStock.BLANK, "card " + card));
        }
        for (CardInstanceId card : List.copyOf(session.state().contents(me, Zone.BATTLEFIELD))) {
            session.submit(new GameEvent.CardMoved(me, card, ZoneRef.of(me, Zone.LIBRARY), Placement.BOTTOM));
        }
        Game game = new Game(table, player, me, session);
        if (game.library().size() < CARDS) {
            throw new AssertionError("the fixture put " + game.library().size() + " cards in the library");
        }
        return game;
    }

    private static byte[] encode(GameEvent event) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            EventCodec.write(out, event);
        } catch (IOException cannotDescribe) {
            throw new IllegalStateException(cannotDescribe);
        }
        return bytes.toByteArray();
    }

    @GameTest(template = "empty")
    public static void acardnobodyopenedstaysinthelibrary(GameTestHelper helper) {
        Game game = game(helper);
        CardInstanceId wanted = game.library().get(6);

        TableActions.handle(game.player(), new TableActionPayload(game.table(), encode(game.toHand(wanted))));
        if (!game.library().contains(wanted)) {
            helper.fail("a client named a card it had never been shown, and was handed it");
            return;
        }
        TableActions.handleAll(game.player(), new TableActionsPayload(game.table(), List.of(encode(new GameEvent.CardMoved(
                game.me(), wanted, ZoneRef.of(game.me(), Zone.LIBRARY), Placement.TOP)))));
        if (game.library().getFirst().equals(wanted)) {
            helper.fail("a client put a card it had never been shown on top of its library");
            return;
        }
        RandomReturns.handle(game.player(), new ToBottomAtRandomPayload(game.table(), List.of(wanted)));
        if (game.library().indexOf(wanted) != 6) {
            helper.fail("a client moved a card it had never been shown under its library");
            return;
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void ahandfulpickedinonelookallcomes(GameTestHelper helper) {
        Game game = game(helper);
        List<CardInstanceId> three = game.library().subList(0, 3);
        int held = game.hand().size();

        TableActions.handle(game.player(), new TableActionPayload(
                game.table(), encode(new GameEvent.LibraryLooked(game.me(), game.me(), 3))));
        TableActions.handleAll(game.player(), new TableActionsPayload(
                game.table(), three.stream().map(card -> encode(game.toHand(card))).toList()));
        if (game.hand().size() != held + 3) {
            helper.fail("three cards were picked out of a look at three and "
                    + (game.hand().size() - held) + " came");
            return;
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void asearchedcardcomes(GameTestHelper helper) {
        Game game = game(helper);
        CardInstanceId wanted = game.library().get(6);
        TableActions.handle(game.player(), new TableActionPayload(
                game.table(), encode(new GameEvent.LibrarySearched(game.me(), game.me()))));
        TableActions.handle(game.player(), new TableActionPayload(game.table(), encode(game.toHand(wanted))));
        if (!game.hand().contains(wanted)) {
            helper.fail("a card fetched by a search did not come");
            return;
        }
        helper.succeed();
    }
}
