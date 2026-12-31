package dev.gathering.client;

import dev.gathering.core.game.CardInstanceId;
import dev.gathering.core.game.SeatId;
import dev.gathering.core.game.Zone;
import dev.gathering.core.game.visibility.CardView;
import dev.gathering.core.game.visibility.GameView;
import dev.gathering.core.game.visibility.SeatView;
import dev.gathering.core.game.visibility.ZoneView;
import dev.gathering.core.ui.CardTravel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;

/**
 * The cards currently in the air between two places on a table.
 * <p>A card that is in a library and then in a hand, with nothing in between, is a card that
 * teleported - and a table where things teleport can only be followed by reading the log. So
 * every board that arrives is compared with the one before it, and whatever changed places is
 * drawn crossing the felt for a moment.
 * <p>Held per table rather than per screen, because both views draw the same flights and a
 * table on a shelf across the room is showing a game somebody else is playing. Nothing here
 * knows anything a client was not already sent: see {@link CardTravel}.
 * <p>Client-only, and touched from the network thread as well as the render thread - a board
 * arrives on one and is drawn on the other - so the maps are synchronized on this class.
 */
public final class ClientCardFlights {

    /**
     * How long a card takes to cross, in milliseconds.
     * <p>Long enough to be followed by eye and short enough not to be waited for. A card that
     * takes half a second to reach a graveyard is a card somebody is watching instead of
     * playing; a card that takes a tenth is a flicker.
     * <p>Measured against {@link net.minecraft.util.Util#getMillis()}, which counts from a
     * monotonic source rather than from the wall clock - a machine that syncs its clock
     * mid-flight must not leave a card hanging in the air.
     */
    public static final long CROSSING = 260L;

    /** One card on its way, with the moment it set off. */
    public record Flight(CardTravel.Move move, long began) {

        /** How far along it is, nought at the start and one at the end. */
        public float progress(long now) {
            long gone = now - began;
            return gone <= 0 ? 0f : Math.min(1f, gone / (float) CROSSING);
        }

        /**
         * Whether it has arrived.
         * <p>A clock that has gone backwards counts as arrived. These times come from a
         * monotonic source so it should not happen, and if it ever does the failure has to
         * be a card that lands early rather than one frozen at its origin for the rest of
         * the session, never pruned because it can never finish.
         */
        public boolean landed(long now) {
            long gone = now - began;
            return gone < 0 || gone >= CROSSING;
        }
    }

    /**
     * The last board seen at each table, and when it was seen.
     * <p>When matters. A table stops sending boards the moment it is out of range or its
     * chunk unloads, and the shape it last sent stays here - so walking back to a game half
     * an hour later would compare a board against one from before lunch. How long is too
     * long is {@link CardTravel#worthComparing(long)}'s to say.
     */
    private record Snapshot(Map<CardTravel.Place, CardTravel.Held> shape, long seen) {
    }

    private static final Map<BlockPos, Snapshot> SEEN = new HashMap<>();

    private static final Map<BlockPos, List<Flight>> FLYING = new HashMap<>();

    /**
     * Cards this client is moving itself, which must not also be drawn flying.
     * <p>A card dragged across the felt has already made the journey under the player's own
     * cursor; drawing a second copy of it setting off from where it started would be the
     * table disagreeing with the hand that moved it.
     */
    private static final Map<CardInstanceId, Long> OWN_DOING = new HashMap<>();

    /** How long a card this client moved stays exempt. One crossing plus a little slack. */
    private static final long OWN_DOING_LASTS = CROSSING * 3;

    private ClientCardFlights() {
    }

    /**
     * The clock every time in here is measured against.
     * <p>Monotonic, and deliberately not the wall clock: a machine that syncs its time in the
     * middle of a card's flight would otherwise leave that card hanging in the air forever,
     * because it could never reach an end that had moved into the past.
     */
    public static long now() {
        return net.minecraft.util.Util.getMillis();
    }

    /** Notes that this client moved this card, so the board agreeing is not news. */
    public static void movedItOurselves(CardInstanceId card, long now) {
        if (card == null) {
            return;
        }
        synchronized (ClientCardFlights.class) {
            OWN_DOING.put(card, now);
        }
    }

    /**
     * Takes a new board and starts a flight for everything that changed places.
     * <p>The first board a table sends starts nothing: everything on it is new, and a game
     * opening with a hundred cards flying out of nowhere is not what anybody meant by
     * following the action.
     */
    public static void arrived(BlockPos table, GameView board, long now) {
        Map<CardTravel.Place, CardTravel.Held> shape = shapeOf(board);
        if (ClientSettings.reducedMotion()) {
            synchronized (ClientCardFlights.class) {
                Snapshot before = SEEN.get(table.immutable());
                if (before != null && CardTravel.worthComparing(now - before.seen())) {
                    // Nothing flies, so the cards are where they went at once - and the pile they
                    // went into is marked from now.
                    for (CardTravel.Move move : CardTravel.between(before.shape(), shape)) {
                        noteArrival(table, move, now);
                    }
                }
            }
            // The board is still followed - the shape is recorded below, so the next update
            // is compared against this one - but nothing is put in the air. A card that moved
            // is simply where it moved to, which is what this setting is asking for: the game
            // remains entirely playable, it just stops animating between states.
            synchronized (ClientCardFlights.class) {
                SEEN.put(table.immutable(), new Snapshot(shape, now));
                List<Flight> flying = FLYING.get(table.immutable());
                if (flying != null) {
                    // Anything already in the air when the setting was turned on lands now
                    // rather than hanging there for ever.
                    flying.clear();
                }
                // Pruned here too. Everything a player moves is noted, and the prune below is the
                // only thing that forgets it - so with reduced motion on, which returns before ever
                // reaching it, the note grew for every card moved for the whole session. It bit
                // only the players who turned the setting on.
                OWN_DOING.entrySet().removeIf(entry -> now - entry.getValue() > OWN_DOING_LASTS);
            }
            return;
        }
        synchronized (ClientCardFlights.class) {
            Snapshot before = SEEN.put(table.immutable(), new Snapshot(shape, now));
            if (before == null || !CardTravel.worthComparing(now - before.seen())) {
                return;
            }
            List<Flight> flying = FLYING.computeIfAbsent(table.immutable(), key -> new ArrayList<>());
            flying.removeIf(flight -> flight.landed(now));
            OWN_DOING.entrySet().removeIf(entry -> now - entry.getValue() > OWN_DOING_LASTS);
            for (CardTravel.Move move : CardTravel.between(before.shape(), shape)) {
                // Marked from when it lands, not when it sets off: a pile that glows before the
                // card has reached it is pointing at the wrong moment.
                noteArrival(table, move, now + CROSSING);
                if (move.card().map(OWN_DOING::containsKey).orElse(false)) {
                    continue;
                }
                flying.add(new Flight(move, now));
            }
        }
    }

    /** A pile cards have just landed in, at a table. */
    private record Arrived(BlockPos table, SeatId seat, Zone zone) {
    }

    /** When cards last landed in each pile, for the glow that marks it. See {@link dev.gathering.core.ui.Arrival}. */
    private static final Map<Arrived, Long> ARRIVED = new HashMap<>();

    /** Notes that cards land in a pile at this moment. Piles only: a card on a mat is itself the mark. Holds the lock. */
    private static void noteArrival(BlockPos table, CardTravel.Move move, long lands) {
        if (!Zone.PILES.contains(move.to().zone())) {
            return;
        }
        long stale = lands - dev.gathering.core.ui.Arrival.LASTS - CROSSING;
        ARRIVED.values().removeIf(when -> when < stale);
        ARRIVED.put(new Arrived(table.immutable(), move.to().seat(), move.to().zone()), lands);
    }

    /**
     * How long ago cards landed in this pile: negative when nothing has lately, or when what is
     * coming is still in the air - which is what {@link dev.gathering.core.ui.Arrival#strength}
     * reads as no glow.
     */
    public static long arrivedSince(BlockPos table, SeatId seat, Zone zone, long now) {
        synchronized (ClientCardFlights.class) {
            Long lands = ARRIVED.get(new Arrived(table, seat, zone));
            if (lands == null || now - lands >= dev.gathering.core.ui.Arrival.LASTS) {
                return Long.MIN_VALUE;
            }
            return now - lands;
        }
    }

    /** What is in the air at this table, oldest first. Never null, often empty. */
    public static List<Flight> at(BlockPos table, long now) {
        synchronized (ClientCardFlights.class) {
            List<Flight> flying = FLYING.get(table);
            if (flying == null || flying.isEmpty()) {
                return List.of();
            }
            flying.removeIf(flight -> flight.landed(now));
            return List.copyOf(flying);
        }
    }

    /** Forgets a table, so a game left and rejoined does not open with a flock of cards. */
    public static void forget(BlockPos table) {
        synchronized (ClientCardFlights.class) {
            SEEN.remove(table);
            FLYING.remove(table);
            ARRIVED.keySet().removeIf(arrived -> arrived.table().equals(table));
        }
    }

    public static void clear() {
        synchronized (ClientCardFlights.class) {
            SEEN.clear();
            FLYING.clear();
            OWN_DOING.clear();
            ARRIVED.clear();
        }
    }

    /**
     * The board as {@link CardTravel} needs it: per zone, how many cards, which of them this
     * client may name, and where each named one is sitting.
     * <p>The spots are in here rather than kept separately, which is what lets a card that
     * has left a mat still be flown from where it was: the comparison holds both boards, so
     * the place a card was is in the older of the two rather than in a memory of its own.
     */
    private static Map<CardTravel.Place, CardTravel.Held> shapeOf(GameView board) {
        Map<CardTravel.Place, CardTravel.Held> shape = new LinkedHashMap<>();
        for (SeatView seat : board.seats()) {
            for (Zone zone : Zone.values()) {
                ZoneView contents = seat.zones().get(zone);
                if (contents == null) {
                    continue;
                }
                List<CardInstanceId> seen = new ArrayList<>();
                Map<CardInstanceId, dev.gathering.core.game.TablePosition> spots = new HashMap<>();
                for (CardView card : contents.cards()) {
                    if (card instanceof CardView.Visible visible) {
                        seen.add(visible.id());
                        card.placedAt().ifPresent(spot -> spots.put(visible.id(), spot));
                    }
                }
                shape.put(new CardTravel.Place(seat.seat(), zone),
                        new CardTravel.Held(contents.count(), seen, spots));
            }
        }
        return shape;
    }

    /**
     * Whether this card is currently crossing the felt.
     * <p>Asked by whatever draws the board, so a card in the air is drawn once. The board
     * that started the flight already has the card at its destination, so without this it
     * was drawn there the instant it moved and drawn again crossing to get there - the card
     * appearing to teleport with a ghost of itself trailing behind.
     */
    public static boolean isFlying(BlockPos table, CardInstanceId card, long now) {
        if (table == null || card == null) {
            return false;
        }
        for (Flight flight : at(table, now)) {
            if (flight.move().card().filter(card::equals).isPresent()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Every card in the air at this table right now, as a set to test against.
     * <p>For a caller asking about a whole board. {@link #isFlying} takes the class monitor - shared
     * with the network thread - and copies the flight list, and it was being called once per card:
     * sixty locks and sixty list copies a frame, at the exact moment the board is busiest, to answer
     * one question sixty times.
     */
    public static java.util.Set<CardInstanceId> flyingAt(BlockPos table, long now) {
        if (table == null) {
            return java.util.Set.of();
        }
        List<Flight> flights = at(table, now);
        if (flights.isEmpty()) {
            return java.util.Set.of();
        }
        java.util.Set<CardInstanceId> inTheAir = new java.util.LinkedHashSet<>();
        for (Flight flight : flights) {
            flight.move().card().ifPresent(inTheAir::add);
        }
        return inTheAir;
    }

    /** Which card, if the viewer may know, so a flight can be drawn face up. */
    public static Optional<CardInstanceId> nameOf(Flight flight) {
        return flight.move().card();
    }

    /** Whose zone a flight starts and ends in, for whatever is drawing it. */
    public static SeatId fromSeat(Flight flight) {
        return flight.move().from().seat();
    }

    public static SeatId toSeat(Flight flight) {
        return flight.move().to().seat();
    }
}
