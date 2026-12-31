package dev.gathering.server;

import dev.gathering.core.game.GameSession;
import dev.gathering.core.game.SeatId;
import dev.gathering.core.game.SessionRecord;
import dev.gathering.core.game.SessionSeed;
import dev.gathering.core.game.UndoMode;
import dev.gathering.core.game.persistence.SessionCipher;
import dev.gathering.core.game.persistence.SessionCodec;
import dev.gathering.core.game.visibility.GameView;
import dev.gathering.core.game.visibility.VisibilityRules;
import dev.gathering.core.game.visibility.Viewer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Games that are over, kept so they can be watched back.
 * <p>This is the moment the mod's architecture was built for and had never claimed. A session
 * is an event log and a seed, so a finished game reproduces exactly - and until now every one
 * of them was thrown away the instant it ended. The argument about what was on top of the
 * library when somebody scried is settleable, and nothing was settling it.
 * <p><b>Only a finished game.</b> A replay reveals hands, libraries and face-down cards -
 * everything the visibility rules spend the whole game hiding - and the only reason that is
 * safe is that there is nothing left to exploit. {@link #keep} refuses to write a session that
 * has not ended, so no file here is of a game still being played, and {@link #frameOf} is the
 * one place in the mod a {@link Viewer.Historian} is constructed.
 * <p>Kept as files under the server's own data directory rather than on the table: a table
 * gets broken, and the game played on it is worth more than the block was. The newest
 * {@link #KEPT} are held and the rest are dropped, because a server that never forgets a game
 * is a server whose disk fills up with them.
 */
public final class Replays {

    private static final Logger LOGGER = LoggerFactory.getLogger("Gathering");

    private static final String FOLDER = "replays";
    private static final String SUFFIX = ".replay";

    /** How many finished games a server keeps. Weeks of play for a busy table. */
    public static final int KEPT = 64;

    /** The byte layout's own version, so a later change can refuse an older file plainly. */
    private static final int VERSION = 4;

    /**
     * The format before a replay said which tournament it was from. Still read, as casual: a
     * game nobody can place in an event is a game shown only to the people who played it, which
     * is the safe way to be wrong.
     */
    private static final int WITHOUT_EVENT = 3;

    private Replays() {
    }

    /**
     * One finished game, as much as a list of them needs to say.
     *
     * @param players who sat at the table, name and account both. The name is what the list
     *                shows; the account is what decides who may open it on a server that
     *                keeps replays for the people who played them
     * @param event   the tournament this game was a match of, or empty for a casual game
     */
    public record Record(String id, long when, List<Played> players, int turns, int steps, int seats,
            java.util.Optional<java.util.UUID> event) {

        public Record {
            event = event == null ? java.util.Optional.empty() : event;
        }

        /** The names, in the order they sat, for anything that only wants to print them. */
        public List<String> names() {
            List<String> named = new ArrayList<>(players.size());
            for (Played played : players) {
                named.add(played.name());
            }
            return List.copyOf(named);
        }

        /** Whether this account is one of the people who played this game. */
        public boolean wasPlayedBy(java.util.UUID who) {
            for (Played played : players) {
                if (played.id().equals(who)) {
                    return true;
                }
            }
            return false;
        }
    }

    /** Somebody who sat at the table this game was played on. */
    public record Played(String name, java.util.UUID id) {
    }

    /**
     * Writes a finished game down.
     * <p>Called as the session ends and before it is forgotten. The file lives inside the
     * world save, so its secret half is sealed with the server's session key exactly as a
     * live game's is: a copied world folder carries the ciphertext and leaves the key behind,
     * which is what the key living in the server's configuration directory is for.
     * Two comments here used to say the opposite - that replays sat in the server's own
     * directory - and on the strength of them the shuffle seed and every library in decklist
     * order were written in plain. They were not: {@link #folder()} has always been inside
     * the save, and says so.
     *
     * @return whether a file was actually written, so nobody is told a game was kept when the
     *         server has replays switched off or the disk refused it
     */
    public static boolean keep(GameSession session, int startingLife, List<Played> players) {
        return keep(session, startingLife, players, java.util.Optional.empty());
    }

    /**
     * @param event the tournament this game was a match of, which decides who may watch it:
     *              a casual game is its players' own, and a tournament's matches go public once
     *              the tournament is over. See {@link ReplayWatch#mayWatch}.
     */
    public static boolean keep(GameSession session, int startingLife, List<Played> players,
            java.util.Optional<java.util.UUID> event) {
        if (session == null || !session.state().ended() || !ReplayWatch.keeping()) {
            return false;
        }
        javax.crypto.SecretKey key = SessionKeyring.key().orElse(null);
        if (key == null) {
            // Without the key the secret half would have to go down in plain or be dropped, and
            // a replay without it cannot reproduce a shuffle. Keeping nothing is the honest one.
            LOGGER.warn("No session key, so this game was not kept");
            return false;
        }
        try {
            // Once: records() hands back a copy of the whole log, and this used to ask twice.
            List<dev.gathering.core.game.SessionRecord> records = session.records();
            SessionCodec.Streams streams = SessionCodec.write(records);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream out = new DataOutputStream(bytes)) {
                out.writeInt(VERSION);
                out.writeLong(System.currentTimeMillis());
                out.writeInt(session.state().seats().size());
                out.writeInt(session.state().turn().turnNumber());
                out.writeInt(startingLife);
                out.writeInt(records.size());
                out.writeUTF(session.undoMode().name());
                java.util.UUID tournament = event == null ? null : event.orElse(null);
                out.writeBoolean(tournament != null);
                if (tournament != null) {
                    out.writeLong(tournament.getMostSignificantBits());
                    out.writeLong(tournament.getLeastSignificantBits());
                }
                // The seed and the secret log, sealed together and bound to what stands in
                // front of them. A replay cannot do without the seed - a shuffle is only
                // reproducible from it - and seed plus decklist is every card anybody drew,
                // which is the pair the live game guards hardest. The game being over makes
                // it safe to show somebody through the mod; it does not make it safe to leave
                // readable in a world folder anybody may copy.
                ByteArrayOutputStream secret = new ByteArrayOutputStream();
                try (DataOutputStream into = new DataOutputStream(secret)) {
                    byte[] seed = session.seed().toBytes();
                    into.writeInt(seed.length);
                    into.write(seed);
                    into.writeInt(streams.secretLog().length);
                    into.write(streams.secretLog());
                }
                byte[] sealed = SessionCipher.seal(key, secret.toByteArray());
                out.writeInt(sealed.length);
                out.write(sealed);
                out.writeInt(players.size());
                for (Played player : players) {
                    out.writeUTF(player.name());
                    out.writeLong(player.id().getMostSignificantBits());
                    out.writeLong(player.id().getLeastSignificantBits());
                }
                out.writeInt(streams.publicLog().length);
                out.write(streams.publicLog());
            }
            Path folder = folder();
            Files.createDirectories(folder);
            // Written under a name the shelf does not list and moved into place, so a replay
            // on the shelf is always a whole one. A server stopped halfway through this used to
            // leave a truncated file with the right suffix, which the list then tried to read.
            Path kept = folder.resolve(System.currentTimeMillis() + "-"
                    + Integer.toHexString(session.hashCode()) + SUFFIX);
            Path writing = kept.resolveSibling(kept.getFileName() + ".writing");
            try {
                Files.write(writing, bytes.toByteArray());
                Files.move(writing, kept, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } finally {
                // Gone either way: moved into place, or a failed attempt that nothing lists and
                // nothing would ever delete - one per game on a nearly full disk.
                Files.deleteIfExists(writing);
            }
            forgetTheOldest();
            return true;
        } catch (IOException | RuntimeException couldNotWrite) {
            // A replay that could not be written is a replay nobody gets to watch, and that is
            // all. It must never be the thing that stops a game from ending.
            LOGGER.warn("Could not keep a replay of the finished game: {}", couldNotWrite.toString());
            return false;
        }
    }

    /**
     * Headers already read, by file name.
     * <p>A replay file is written once and never edited, so a header read from it is true for
     * as long as the file exists. Bounded by the shelf's own cap.
     */
    // statecheck: emptied by clearHeaders, which ReplayWatch.clear calls
    private static final java.util.Map<String, Record> HEADERS =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** Forgets what has been read, for a server that is stopping. */
    public static void clearHeaders() {
        HEADERS.clear();
    }

    /** What has been kept, newest first. */
    public static List<Record> kept() {
        List<Record> found = new ArrayList<>();
        for (Path file : files()) {
            headerOf(file).ifPresent(found::add);
        }
        found.sort(Comparator.comparingLong(Record::when).reversed());
        return List.copyOf(found);
    }

    /**
     * The board at one step of a replay, as somebody entitled to all of it would have seen it.
     * <p>Folded here rather than on the client, and this is the whole security argument: the
     * seed and the sealed events never leave the server, so what crosses the wire is a board
     * and not the means to reconstruct one. A client that asked for step forty gets step forty
     * and learns nothing about how it was arrived at.
     *
     * @param step how many of the game's actions to apply, from none to all of them
     */
    public static java.util.Optional<GameView> frameOf(String id, int step) {
        return hold(id).map(watching -> watching.frameAt(step));
    }

    /**
     * A replay held open, so watching one costs a fold of the whole game once.
     * <p>Playback asks for step N, then N+1, then N+2, several times a second, and the board
     * at each of those is the board at the one before it with a single record applied. Folding
     * from the start each time measured at thirty-three milliseconds on a four-thousand-event
     * game - two thirds of a tick, per frame, per watcher - and this is what makes it one
     * event instead. Scrubbing backwards folds again from the front, which is rare and is
     * what somebody dragging a bar has already accepted the cost of.
     * <p>Server thread only, like everything that touches a session.
     */
    public static final class Watching {

        /** How much of the log a frame carries: what a live board sends, for the same reason. */
        static final int LOG_LINES_IN_A_FRAME = 40;

        private final String id;
        private final List<SessionRecord> records;
        private final List<SeatId> seats;
        private final int startingLife;
        private final SessionSeed seed;
        private final UndoMode undoMode;

        private GameSession session;
        private int at;

        private Watching(String id, List<SessionRecord> records, List<SeatId> seats,
                int startingLife, SessionSeed seed, UndoMode undoMode) {
            this.id = id;
            this.records = records;
            this.seats = seats;
            this.startingLife = startingLife;
            this.seed = seed;
            this.undoMode = undoMode;
            this.session = GameSession.restore(seats, startingLife, seed, undoMode, List.of());
            this.at = 0;
        }

        public String id() {
            return id;
        }

        /** How many steps this game has, which is what a scrubber is drawn against. */
        public int steps() {
            return records.size();
        }

        /** Which step this replay is folded to right now, so a caller can tell cheap from dear. */
        public int stepNow() {
            return at;
        }

        /**
         * The board at one step, as somebody entitled to all of it would have seen it.
         * <p>Not for a tick when the step is behind where this already is: nothing can be
         * taken off a fold, so a scrub backwards restores the session from the front. See
         * {@link Replays#worker()}, and {@code ReplayWatch}, which decides which side of that
         * line a given request falls on.
         */
        public GameView frameAt(int step) {
            int wanted = Math.clamp(step, 0, records.size());
            if (wanted < at) {
                // Backwards. Nothing can be taken off a fold, so it starts again.
                session = GameSession.restore(
                        seats, startingLife, seed, undoMode, records.subList(0, wanted));
            } else if (wanted > at) {
                session.extendWith(records.subList(at, wanted));
            }
            at = wanted;
            // The tail, as a live board sends: a frame that carried the whole log grew with
            // every step until a long game's last frames were bigger than a payload may be,
            // and the watcher was disconnected at the end of the game they were watching.
            return VisibilityRules.viewFor(session.state(), Viewer.HISTORIAN, session.recentLog(LOG_LINES_IN_A_FRAME));
        }
    }

    /**
     * The thread a replay is read and folded on.
     * <p>Neither of those belongs in a tick. Opening one reads the whole file and
     * deserializes every record; a backwards scrub folds the game again from the front, which
     * measured at thirty-three milliseconds on a four-thousand-event game - two thirds of a
     * tick, and a dragged scrubber asks several times a second. A step forward is one record
     * applied and stays where it is.
     * <p>One thread, because a fold is a fold of one game and two of them racing on the same
     * held replay would be two halves of two different boards. Whoever hands work to this has
     * to make sure a watcher has only one job out at a time; see {@code ReplayWatch}.
     */
    private static volatile java.util.concurrent.ExecutorService worker;

    /** That thread, made on the first replay anybody opens. */
    public static synchronized java.util.concurrent.Executor worker() {
        if (worker == null || worker.isShutdown()) {
            worker = java.util.concurrent.Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, "gathering-replays");
                thread.setDaemon(true);
                return thread;
            });
        }
        return worker;
    }

    /** Stops the replay thread, for a server that is going away. */
    public static synchronized void stopWorking() {
        if (worker != null) {
            worker.shutdownNow();
            worker = null;
        }
    }

    /**
     * Opens a replay and holds it, ready to be scrubbed.
     * <p>The id is matched against the names of the files that are really there rather than
     * resolved as a path, so a client cannot name a file the server never offered it.
     */
    public static java.util.Optional<Watching> hold(String id) {
        // Reads a whole file and deserializes every record in it. Not for a tick: see
        // worker(), and ReplayWatch, which is the only thing that calls this.
        for (Path file : files()) {
            if (file.getFileName().toString().equals(id)) {
                return read(file).map(game -> new Watching(id, game.records(), game.seats(),
                        game.startingLife(), game.seed(), game.undoMode()));
            }
        }
        return java.util.Optional.empty();
    }

    /** How many steps a replay has, which is what a scrubber is drawn against. */
    public static int stepsIn(String id) {
        return headerOf(id).map(Record::steps).orElse(0);
    }

    /**
     * One kept game by its id, without reading the rest of the shelf.
     * <p>Its own method because scrubbing asks for a frame four times a second and the
     * obvious way to answer - list everything and find the one - reads and parses every
     * header on the server for each of those. The id is matched against the file names that
     * are really there, exactly as {@link #frameOf} does, so a name the server never offered
     * still opens nothing.
     * <p>And one already read is answered without looking at the folder at all: a name only gets into
     * that memory by having been a file here, and leaves it when the file does.
     */
    public static java.util.Optional<Record> headerOf(String id) {
        Record known = id == null ? null : HEADERS.get(id);
        if (known != null) {
            return java.util.Optional.of(known);
        }
        for (Path file : files()) {
            if (file.getFileName().toString().equals(id)) {
                return headerOf(file);
            }
        }
        return java.util.Optional.empty();
    }

    /** Everything a replay file holds, once it has been read. */
    private record Game(
            List<SeatId> seats, int startingLife, SessionSeed seed, UndoMode undoMode,
            List<SessionRecord> records) {
    }

    /**
     * Reads a replay file whole.
     * <p>The records are handed back rather than folded, because what wants folding depends
     * on which step somebody is looking at - see {@link Watching}.
     */
    private static java.util.Optional<Game> read(Path file) {
        try (DataInputStream in = new DataInputStream(
                new ByteArrayInputStream(Files.readAllBytes(file)))) {
            int version = in.readInt();
            if (version != VERSION && version != WITHOUT_EVENT) {
                return java.util.Optional.empty();
            }
            in.readLong();
            int seats = in.readInt();
            in.readInt();
            int startingLife = in.readInt();
            in.readInt();
            UndoMode undoMode = UndoMode.valueOf(in.readUTF());
            readEvent(in, version);
            javax.crypto.SecretKey key = SessionKeyring.key().orElse(null);
            if (key == null) {
                LOGGER.warn("A replay cannot be opened without this server's session key");
                return java.util.Optional.empty();
            }
            byte[] sealed = new byte[in.readInt()];
            in.readFully(sealed);
            SessionSeed seed;
            byte[] secretLog;
            try (DataInputStream secret = new DataInputStream(new ByteArrayInputStream(
                    SessionCipher.open(key, sealed)))) {
                seed = SessionSeed.fromBytes(secret.readNBytes(secret.readInt()));
                secretLog = secret.readNBytes(secret.readInt());
            }
            int players = in.readInt();
            for (int index = 0; index < players; index++) {
                in.readUTF();
                in.readLong();
                in.readLong();
            }
            byte[] publicLog = new byte[in.readInt()];
            in.readFully(publicLog);

            return java.util.Optional.of(new Game(
                    seatsOf(seats), startingLife, seed, undoMode,
                    SessionCodec.read(publicLog, secretLog)));
        } catch (IOException | RuntimeException | SessionCipher.SealedStreamException unreadable) {
            LOGGER.warn("A replay would not open: {}", unreadable.toString());
            return java.util.Optional.empty();
        }
    }

    /**
     * The few hundred bytes at the front of a replay, without reading the rest of it.
     * <p>This used to read the whole file to answer "who played this and how long was it" -
     * and every frame a watcher asks for checks the header first, so scrubbing through a long
     * game re-read the entire game off disk several times a second, on the server thread.
     * A stream stops at the header; the cache below stops even that happening twice.
     */
    private static java.util.Optional<Record> headerOf(Path file) {
        Record remembered = HEADERS.get(file.getFileName().toString());
        if (remembered != null) {
            return java.util.Optional.of(remembered);
        }
        try (DataInputStream in = new DataInputStream(
                new java.io.BufferedInputStream(Files.newInputStream(file)))) {
            int version = in.readInt();
            if (version != VERSION && version != WITHOUT_EVENT) {
                return java.util.Optional.empty();
            }
            long when = in.readLong();
            int seats = in.readInt();
            int turns = in.readInt();
            in.readInt();
            int steps = in.readInt();
            in.readUTF();
            java.util.Optional<java.util.UUID> event = readEvent(in, version);
            in.readNBytes(in.readInt());
            int players = in.readInt();
            List<Played> named = new ArrayList<>(players);
            for (int index = 0; index < players; index++) {
                String name = in.readUTF();
                named.add(new Played(name, new java.util.UUID(in.readLong(), in.readLong())));
            }
            Record header = new Record(
                    file.getFileName().toString(), when, named, turns, steps, seats, event);
            // Kept: a replay file never changes once written, so its header is the same
            // answer every time somebody asks. The shelf is capped, so this is too.
            HEADERS.put(header.id(), header);
            return java.util.Optional.of(header);
        } catch (IOException | RuntimeException unreadable) {
            return java.util.Optional.empty();
        }
    }

    /** Which tournament a replay was from, in a format that says; none in one that does not. */
    private static java.util.Optional<java.util.UUID> readEvent(DataInputStream in, int version)
            throws IOException {
        if (version == WITHOUT_EVENT || !in.readBoolean()) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(new java.util.UUID(in.readLong(), in.readLong()));
    }

    private static List<SeatId> seatsOf(int howMany) {
        List<SeatId> seats = new ArrayList<>(howMany);
        for (int index = 0; index < howMany; index++) {
            seats.add(new SeatId(index));
        }
        return seats;
    }

    private static List<Path> files() {
        Path folder;
        try {
            folder = folder();
        } catch (RuntimeException noPlatform) {
            return List.of();
        }
        if (folder == null || !Files.isDirectory(folder)) {
            return List.of();
        }
        try (var listing = Files.list(folder)) {
            return listing.filter(path -> path.getFileName().toString().endsWith(SUFFIX))
                    .sorted(Comparator.comparing((Path path) -> path.getFileName().toString()).reversed())
                    .toList();
        } catch (IOException unreadable) {
            return List.of();
        }
    }

    /** Drops the oldest past the cap, so a long-lived server does not fill up with games. */
    private static void forgetTheOldest() {
        List<Path> files = files();
        for (int index = KEPT; index < files.size(); index++) {
            try {
                HEADERS.remove(files.get(index).getFileName().toString());
                Files.deleteIfExists(files.get(index));
            } catch (IOException couldNotDelete) {
                LOGGER.warn("Could not drop an old replay: {}", couldNotDelete.toString());
            }
        }
    }

    /**
     * Where this save keeps its replays.
     * <p>Inside the save, because a replay is a record of a game played in one world and has
     * no business showing up in the list of another. Under the game directory it did: two
     * single-player worlds in one installation shared one shelf.
     * <p>Throws when no server is running, which every caller already treats as "there is no
     * shelf to read": writing a replay warns and carries on, listing them returns nothing.
     */
    private static Path folder() {
        return ServerRun.inSave(FOLDER)
                .orElseThrow(() -> new IllegalStateException("No server is running"));
    }
}
