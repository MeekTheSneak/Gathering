package dev.gathering.core.booster;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.gathering.core.card.SetCode;
import dev.gathering.core.net.FetchException;
import dev.gathering.core.net.HttpFetcher;
import dev.gathering.core.net.HttpTransport;
import dev.gathering.core.net.RateLimiter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Where collation comes from: one MTGJSON set file at a time, cached on disk.
 * <p>Per set on demand, never the everything file. MTGJSON publishes one download with every
 * set in it and it is enormous; a server that wants to sell this month's boosters wants this
 * month's set, and the file for it is a few megabytes.
 * <p>It follows a pack where it reaches. A modern booster's Special Guest or List slot is
 * printed in a different set, and the file says which, so asking for one set quietly fetches
 * the handful it points at and comes back with every kind of pack openable rather than with
 * most of them dropped. A companion set that cannot be fetched is a note on the reading, not
 * a failure: the packs that do not need it still open.
 * <p>The set code is checked before it is put in a URL or a path. It arrives from a server
 * config, and a config value is a thing a person typed.
 * <p>This blocks on the network and on the disk. Pure core with an injected transport, so it
 * knows nothing about threads; keeping it off every game thread is the adapter layer's job.
 */
public final class MtgjsonFeed {

    public static final String DEFAULT_BASE_URL = "https://mtgjson.com/api/v5";

    /**
     * How long a cached set file is trusted for.
     * <p>Collation for a released set does not change, but MTGJSON corrects data, and a week
     * is short enough to pick a correction up and long enough that a server never fetches the
     * same file twice in a session.
     */
    public static final long DEFAULT_MAX_AGE_MILLIS = 7L * 24 * 60 * 60 * 1000;

    /**
     * How long a set that came out a while ago is trusted for.
     * <p>Three months rather than a week. A set's collation is settled within weeks of release, and a
     * server drawing from every set was downloading all of them again every seven days - a few
     * megabytes each, several hundred sets - to learn nothing had changed.
     */
    public static final long SETTLED_MAX_AGE_MILLIS = 90L * 24 * 60 * 60 * 1000;

    /** How long after its release a set counts as settled. */
    static final long SETTLES_AFTER_MILLIS = 120L * 24 * 60 * 60 * 1000;

    /**
     * As many sets as one set's packs are read out of, itself among them, with room to spare.
     * <p>Counted off the real files: the boosters of one set reach into eight others at most, and
     * into twenty-six with its promo packs, which draw on prerelease sets of half a megabyte each.
     * It was twelve, and every set with a promo pack since Zendikar Rising ran out of it.
     */
    private static final int MOST_COMPANION_SETS = 32;

    /**
     * How many companions in a row may fail to come before the rest are only looked for on the disk.
     * <p>Each one that does not answer is asked four times with a longer wait before each, which is
     * right for one busy moment and minutes of somebody holding a pack when MTGJSON is down and there
     * are thirty of them. Two rather than one, so a single file with something wrong with it does not
     * keep the ones listed after it from ever being asked for.
     */
    private static final int MOST_UNANSWERED = 2;

    /** A set file is a few megabytes. Anything this size is not one. */
    private static final int MOST_BODY_CHARACTERS = 96 * 1024 * 1024;

    /** MTGJSON's name for the list of every set, which is not a set code. */
    private static final String SET_LIST = "SetList";

    private final HttpFetcher fetcher;
    private final String baseUrl;
    private final Map<String, String> headers;
    private final Path cacheRoot;
    private final long maxAgeMillis;
    private final RateLimiter.Clock clock;

    /**
     * What each companion set lends a pack, read once per feed.
     * <p>Every modern set's play booster reaches into The List, and The List's file is seventeen megabytes:
     * the first pack of each set parsed it again, which was most of the wait on that pack.
     */
    private final Map<String, Lent> lent = java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<String, Lent>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Lent> eldest) {
                    return size() > MOST_COMPANIONS_KEPT;
                }
            });

    /**
     * How many companion sets are kept parsed at once.
     * <p>The List alone is seventeen megabytes of json and a few thousand printings once parsed, so
     * these are not small. A session plays a handful of sets and every one of them borrows from the
     * same one or two companions, which is what makes the memo worth having; keeping every companion
     * a long-running server ever touched is not. As many as one set may borrow from, so that a set's
     * promo packs - a dozen prerelease sets, a few hundred cards each - do not push The List out.
     */
    private static final int MOST_COMPANIONS_KEPT = MOST_COMPANION_SETS;

    /** A companion set's printings and colors, which is all a pack or a deck borrows from it. */
    public record Lent(Map<String, UUID> printings, Map<UUID, String> colors) {
    }

    /**
     * The last few set files parsed, kept so reading a set's packs and then its products does not parse
     * the same megabytes twice. Two, because that is the pair; bigger would hold hundreds of megabytes of
     * parsed JSON for nothing.
     */
    private final Map<String, JsonObject> recentlyParsed = new LinkedHashMap<>(4, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, JsonObject> eldest) {
            return size() > 2;
        }
    };

    public MtgjsonFeed(HttpTransport transport, RateLimiter rateLimiter, String userAgent,
            Path cacheRoot) throws IOException {
        this(new HttpFetcher(transport, rateLimiter), userAgent, DEFAULT_BASE_URL, cacheRoot,
                DEFAULT_MAX_AGE_MILLIS, System::currentTimeMillis);
    }

    public MtgjsonFeed(
            HttpFetcher fetcher,
            String userAgent,
            String baseUrl,
            Path cacheRoot,
            long maxAgeMillis,
            RateLimiter.Clock clock) throws IOException {
        this.fetcher = Objects.requireNonNull(fetcher, "fetcher");
        this.baseUrl = stripTrailingSlash(Objects.requireNonNull(baseUrl, "baseUrl"));
        this.headers = Map.of(
                "User-Agent", Objects.requireNonNull(userAgent, "userAgent"),
                "Accept", "application/json");
        this.cacheRoot = Objects.requireNonNull(cacheRoot, "cacheRoot");
        this.maxAgeMillis = Math.max(0, maxAgeMillis);
        this.clock = Objects.requireNonNull(clock, "clock");
        Files.createDirectories(cacheRoot);
    }

    /**
     * Everything openable for one set, having fetched whatever its packs reach into.
     *
     * @param setCode the set as MTGJSON and Scryfall both write it - "blb", "dmu"
     * @throws IOException when the set file could not be fetched, which is worth trying
     *                     again later. A file that arrives and is not collation is not a
     *                     failure: it comes back as a set with none, which is what it means.
     */
    public MtgjsonCollation.Reading collationFor(String setCode) throws IOException {
        String code = checked(setCode);
        JsonObject file = setFile(code).orElse(null);
        if (file == null) {
            return new MtgjsonCollation.Reading(code.toLowerCase(Locale.ROOT), Map.of(), List.of(),
                    List.of(code + " is not a set MTGJSON has a file for"));
        }

        Map<String, UUID> bridge = new LinkedHashMap<>();
        // The colors of every card the sheets can reach, gathered the same way and from the
        // same files as the identity bridge. A balanced sheet is cut so the strip a pack
        // comes off crosses all five colors, and reproducing that needs to know which color
        // each card is - which the sheets themselves do not say and the set files do.
        Map<UUID, String> colors = new LinkedHashMap<>();
        Companions companions = companionsOf(code, MOST_COMPANION_SETS);
        MtgjsonCollation.Reading reading;
        try {
            bridge.putAll(MtgjsonCollation.printings(file));
            colors.putAll(MtgjsonCollation.colors(file));
            reading = MtgjsonCollation.read(file, bridge, colors);
        } catch (BoosterCodecException notCollation) {
            // A file that arrived and is not what this thinks a set file is. Reported as a
            // set with no collation rather than as a failure, because that is what it means
            // to everything downstream: the packs fall back to plain rarity odds, which is
            // the same answer a set nobody has published anything for gets. Failing instead
            // would take the set's cards down with the file - and they are fine.
            return new MtgjsonCollation.Reading(code.toLowerCase(Locale.ROOT), Map.of(), List.of(),
                    List.of(code + "'s collation could not be read: " + notCollation.getMessage()));
        }

        // One round is enough for real data - a set names every source its packs use up front -
        // but it loops until nothing new arrives, so a source that itself names a source is
        // followed rather than half read.
        while (!reading.alsoNeeds().isEmpty()) {
            boolean anythingNew = false;
            for (String needed : reading.alsoNeeds()) {
                Lent borrowed = companions.ask(needed).orElse(null);
                if (borrowed != null) {
                    bridge.putAll(borrowed.printings());
                    colors.putAll(borrowed.colors());
                    anythingNew = true;
                }
            }
            if (!anythingNew) {
                break;
            }
            try {
                reading = MtgjsonCollation.read(file, bridge, colors);
            } catch (BoosterCodecException notCollation) {
                // It read once already, so this cannot happen for the file itself - only for
                // something a companion brought with it. Kept rather than thrown away: what
                // was read before the companion arrived is still a true answer.
                companions.troubles.add("re-reading with " + companions.asked + " failed: "
                        + notCollation.getMessage());
                break;
            }
        }

        if (companions.troubles().isEmpty()) {
            return reading;
        }
        List<String> notes = new ArrayList<>(reading.notes());
        notes.addAll(companions.troubles());
        return new MtgjsonCollation.Reading(reading.setCode(), reading.packs(), reading.alsoNeeds(), notes,
                companions.worthAskingAgain());
    }

    /**
     * The sets one set borrows from, asked for one at a time.
     *
     * @param setCode the set doing the borrowing, which is never its own companion
     * @param most    how many sets to read altogether, that one among them
     */
    public Companions companionsOf(String setCode, int most) throws FetchException {
        return new Companions(checked(setCode), most);
    }

    /**
     * One set's companions: what has been asked for, what came of it, and when to stop.
     * <p>A companion that will not come is a reason for some of a set not to be read, not a reason for
     * the whole of it to fail. Said out loud, and then carried on past.
     */
    public final class Companions {

        private final int most;
        private final Set<String> asked = new LinkedHashSet<>();
        private final List<String> troubles = new ArrayList<>();
        private int unanswered;
        private boolean askingAgain;
        private boolean full;

        private Companions(String own, int most) {
            this.most = most;
            asked.add(own);
        }

        /** What this set lends, or empty where it was asked for before, will not come or is one too many. */
        public Optional<Lent> ask(String setCode) {
            String companion = SetCode.upper(setCode).orElse(null);
            if (companion == null) {
                if (asked.add(setCode)) {
                    troubles.add("'" + setCode + "' is not a set code");
                }
                return Optional.empty();
            }
            // Asked about already - either it came, or it did not and has its own note.
            if (full || asked.contains(companion)) {
                return Optional.empty();
            }
            if (asked.size() >= most) {
                full = true;
                troubles.add("stopped after " + most + " sets; " + companion + " and any after it were not fetched");
                return Optional.empty();
            }
            asked.add(companion);
            boolean onDisk = isOnDisk(companion);
            if (unanswered >= MOST_UNANSWERED && !onDisk) {
                troubles.add(companion + " was not asked for, because MTGJSON was not answering");
                return Optional.empty();
            }
            try {
                Optional<Lent> borrowed = borrow(companion);
                if (!onDisk) {
                    // Only a file that had to be fetched says that MTGJSON is answering.
                    unanswered = 0;
                }
                if (borrowed.isEmpty()) {
                    troubles.add(companion + " is not a set MTGJSON has a file for");
                }
                return borrowed;
            } catch (IOException couldNotFetch) {
                unanswered++;
                askingAgain = true;
                troubles.add(companion + " could not be fetched: " + couldNotFetch.getMessage());
            } catch (BoosterCodecException notASetFile) {
                troubles.add(companion + " is not a set file: " + notASetFile.getMessage());
            }
            return Optional.empty();
        }

        /** Whether this set has been asked for, whatever came of it. */
        public boolean hasAsked(String setCode) {
            return full || asked.contains(SetCode.upper(setCode).orElse(setCode));
        }

        /** Everything that did not come and why, in plain words. */
        public List<String> troubles() {
            return List.copyOf(troubles);
        }

        /** Whether anything that did not come might another time. */
        public boolean worthAskingAgain() {
            return askingAgain;
        }
    }

    /** What one companion set lends, out of the memo if it has been read; empty if it has no file. */
    private Optional<Lent> borrow(String companion) throws IOException, BoosterCodecException {
        Lent borrowed = lent.get(companion);
        if (borrowed == null) {
            Optional<JsonObject> fetched = file(companion);
            if (fetched.isEmpty()) {
                return Optional.empty();
            }
            borrowed = new Lent(Map.copyOf(MtgjsonCollation.printings(fetched.get())),
                    Map.copyOf(MtgjsonCollation.colors(fetched.get())));
            lent.put(companion, borrowed);
            // What it lends is kept and the parsed file is not. One borrowed from is seldom the next one
            // read, The List's is close to a hundred megabytes of objects, and it would push out the file
            // of the set doing the borrowing, whose products are usually what is read after its packs.
            synchronized (recentlyParsed) {
                recentlyParsed.remove(companion);
            }
        }
        return Optional.of(borrowed);
    }

    /**
     * One set's file, from the cache if it is there and recent, otherwise from MTGJSON.
     * <p>And from the cache whatever its age if MTGJSON cannot be reached. A file a week old says
     * the same thing as this week's in all but a corrected line or two, and refusing it because the
     * network was down left a server that had every file it needed with nothing to sell.
     *
     * @return empty if MTGJSON has no file for that set, which is an answer rather than a
     *         failure - not every set code is a set with a file
     */
    public Optional<JsonObject> setFile(String setCode) throws IOException {
        return file(checked(setCode));
    }

    /**
     * MTGJSON's one list of every set there has ever been.
     * <p>Around ten megabytes, and it carries each set's sealed product with it. That is the
     * whole of what a server needs to know which sets sell which boosters, so a server drawing
     * its packs from every set reads this one file rather than the several hundred set files
     * it would otherwise fetch to learn the same thing. What is actually inside a product -
     * the printings and the decks - still comes from that product's own set file, and only
     * when somebody opens one.
     */
    public Optional<JsonObject> setList() throws IOException {
        return file(SET_LIST);
    }

    private Optional<JsonObject> file(String code) throws IOException {
        Path cached = cacheRoot.resolve(code + ".json");
        try {
            return freshFile(cached, code);
        } catch (IOException couldNotFetch) {
            if (!Files.isRegularFile(cached)) {
                throw couldNotFetch;
            }
            try {
                return Optional.of(parse(Files.readString(cached, StandardCharsets.UTF_8), code));
            } catch (IOException unreadable) {
                couldNotFetch.addSuppressed(unreadable);
                throw couldNotFetch;
            }
        }
    }

    private Optional<JsonObject> freshFile(Path cached, String code) throws IOException {
        if (isFresh(cached, code)) {
            synchronized (recentlyParsed) {
                JsonObject parsed = recentlyParsed.get(code);
                if (parsed != null) {
                    return Optional.of(parsed);
                }
            }
            try {
                JsonObject parsed = parse(Files.readString(cached, StandardCharsets.UTF_8), code);
                synchronized (recentlyParsed) {
                    recentlyParsed.put(code, parsed);
                }
                return Optional.of(parsed);
            } catch (IOException unreadable) {
                // A half-written or corrupted cache file is not worth a failure when the
                // original is one request away.
                Files.deleteIfExists(cached);
            }
        }

        HttpTransport.HttpReply reply = fetcher.get(
                baseUrl + "/" + code + ".json", headers, "fetching collation for " + code);
        if (reply.status() == 404) {
            return Optional.empty();
        }
        String body = reply.body() == null ? "" : reply.body();
        if (body.length() > MOST_BODY_CHARACTERS) {
            throw new FetchException(
                    code + " came back as " + body.length() + " characters, which is not a set file",
                    reply.status());
        }
        JsonObject file = parse(body, code);
        synchronized (recentlyParsed) {
            recentlyParsed.put(code, file);
        }
        // Which day the set came out, beside the file, so its age can be judged without parsing it.
        String released = releaseDateOf(file);
        if (!released.isEmpty()) {
            Files.writeString(cacheRoot.resolve(code + ".released"), released, StandardCharsets.UTF_8);
        }
        // Written somewhere else and moved into place, so a fetch cut off half way through
        // leaves the previous file rather than a broken one - and to a name of its own, so
        // two callers after the same set cannot write into each other's.
        Path temporary = Files.createTempFile(cacheRoot, code + "-", ".part");
        try {
            Files.writeString(temporary, body, StandardCharsets.UTF_8);
            Files.move(temporary, cached, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
        return Optional.of(file);
    }

    // ------------------------------------------------------------------- bits

    private boolean isOnDisk(String code) {
        return Files.isRegularFile(cacheRoot.resolve(code + ".json"));
    }

    private boolean isFresh(Path cached, String code) throws IOException {
        if (!Files.isRegularFile(cached)) {
            return false;
        }
        long now = clock.currentTimeMillis();
        long age = now - Files.getLastModifiedTime(cached).toMillis();
        return age >= 0 && age < (settled(code, now) ? Math.max(maxAgeMillis, SETTLED_MAX_AGE_MILLIS) : maxAgeMillis);
    }

    /** Whether a set came out long enough ago that its file has stopped changing. */
    private boolean settled(String code, long now) {
        Path said = cacheRoot.resolve(code + ".released");
        try {
            if (!Files.isRegularFile(said)) {
                return false;
            }
            long released = java.time.LocalDate.parse(Files.readString(said, StandardCharsets.UTF_8).trim())
                    .atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli();
            return now - released > SETTLES_AFTER_MILLIS;
        } catch (IOException | RuntimeException unreadable) {
            return false;
        }
    }

    /** A set file's release date as it writes it, or blank. */
    private static String releaseDateOf(JsonObject file) {
        JsonElement data = file.get("data");
        if (data == null || !data.isJsonObject()) {
            return "";
        }
        JsonElement date = data.getAsJsonObject().get("releaseDate");
        String said = date != null && date.isJsonPrimitive() ? date.getAsString().trim() : "";
        return said.matches("\\d{4}-\\d{2}-\\d{2}") ? said : "";
    }

    private static JsonObject parse(String body, String code) throws FetchException {
        try {
            JsonElement element = JsonParser.parseString(body);
            if (!element.isJsonObject()) {
                throw new FetchException(code + " came back as something other than a set", -1);
            }
            return element.getAsJsonObject();
        } catch (RuntimeException notJson) {
            throw new FetchException(code + " came back as something that is not JSON", notJson);
        }
    }

    /**
     * A set code as MTGJSON names its files, or a refusal.
     * <p>What counts as one is {@link SetCode}'s to say - this value goes into a URL and into
     * a file name and arrives from a server config, and that rule is worth having exactly one
     * of. All this adds is the case MTGJSON writes them in and the refusal a caller can show.
     */
    private static String checked(String setCode) throws FetchException {
        return SetCode.upper(setCode).orElseThrow(
                () -> new FetchException("'" + setCode + "' is not a set code", -1));
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
