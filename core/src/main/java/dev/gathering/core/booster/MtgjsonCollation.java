package dev.gathering.core.booster;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Reads real collation out of one MTGJSON set file.
 * <p>The interpreter next door consumes data and knows nothing about any set, which is what
 * makes it work for every set past and future. This is where the data comes from: MTGJSON
 * publishes, per set, the actual print sheets and the actual pack arrangements, and they map
 * onto the interpreter's own concepts almost exactly, because both are describing the same
 * physical thing.
 * <p>The shapes were read off the published data model and off real set files, not off a
 * memory of them; checked against MTGJSON 5.3.0. A sheet there is
 * {@code { foil, allowDuplicates?, fixed?, balanceColors?, totalWeight, cards: { uuid: weight } }}
 * and a pack arrangement is {@code { weight, contents: { sheetName: count } }}, which is
 * {@link BoosterSheet} and {@link BoosterVariant} under other names.
 * <p>Two things do not map, and both are handled rather than ignored:
 * <p><b>Identity.</b> MTGJSON keys cards by its own uuid, and this mod's one canonical
 * identity is the Scryfall printing id. Every card in a set file carries both, so a set file
 * is its own bridge - but a sheet may name cards printed in <em>another</em> set. The List
 * slot in a modern set booster is nothing but that. So the bridge is a parameter: hand in the
 * printings from as many set files as you have, and what could not be bridged is reported
 * rather than quietly dropped, along with the set codes to go and fetch.
 * <p><b>Color balancing.</b> Real common sheets are cut so a pack is not five cards of one
 * color. MTGJSON says which sheets that applies to; this reproduces the sheet and the odds
 * but not the balancing, and says so in the reading's notes rather than pretending otherwise.
 * <p>Strict where the file makes a claim it can check. MTGJSON writes down both a sheet's
 * total weight and every card's weight, and both a pack's total weight and every arrangement's
 * weight; if those disagree the file is not what this thinks it is, and reading on would
 * produce packs that are wrong in a way nobody could see. Every real set checked agrees, so a
 * disagreement is news.
 * <p>Pure. Nothing here reaches a network or a file; something else fetches the JSON.
 */
public final class MtgjsonCollation {

    private MtgjsonCollation() {
    }

    /**
     * What one set file's collation came to.
     *
     * @param setCode   the set read, lower case as Scryfall writes it
     * @param packs     the kinds of pack that can be opened, by kind ("draft", "play",
     *                  "collector"), in the order the file wrote them
     * @param alsoNeeds set codes, as MTGJSON writes them, whose printings would have completed
     *                  a kind that came out short or was dropped, the ones the packs people buy
     *                  want before the rest. Read those files too and pass their printings in.
     * @param notes     everything that was dropped or not reproduced, in plain words, so an
     *                  admin looking at a set that opens oddly has somewhere to look
     * @param worthRereading whether something it wanted would not come this time, so that the
     *                  same set read again in a while may hold more. Not true of a set that is
     *                  short for good: a file MTGJSON does not have is not on its way.
     */
    public record Reading(
            String setCode,
            Map<String, BoosterConfig> packs,
            List<String> alsoNeeds,
            List<String> notes,
            boolean worthRereading) {

        public Reading {
            setCode = setCode == null ? "" : setCode;
            packs = packs == null
                    ? Map.of()
                    // Not Map.copyOf: the order kinds were published in is the order they are
                    // offered in, and a per-launch hash order would reshuffle a shop's shelf
                    // every restart.
                    : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(packs));
            alsoNeeds = alsoNeeds == null ? List.of() : List.copyOf(alsoNeeds);
            notes = notes == null ? List.of() : List.copyOf(notes);
        }

        /** A reading with nothing outstanding: what it holds is what there is. */
        public Reading(String setCode, Map<String, BoosterConfig> packs, List<String> alsoNeeds,
                List<String> notes) {
            this(setCode, packs, alsoNeeds, notes, false);
        }

        /** Whether anything at all can be opened from this set. */
        public boolean isEmpty() {
            return packs.isEmpty();
        }

        /** One kind of pack, or null if this set does not publish that one. */
        public BoosterConfig pack(String kind) {
            return packs.get(kind == null ? "" : kind.trim().toLowerCase(Locale.ROOT));
        }
    }

    /**
     * The uuid-to-printing bridge one set file carries.
     * <p>Every card and token in the file, keyed by the uuid its sheets refer to them by. Join
     * several of these to open a set whose packs reach into other sets.
     */
    public static Map<String, UUID> printings(JsonObject file) throws BoosterCodecException {
        JsonObject data = BoosterCodec.object(file, "data");
        Map<String, UUID> bridge = new LinkedHashMap<>();
        gather(bridge, data, "cards");
        gather(bridge, data, "tokens");
        return bridge;
    }

    /**
     * The color of every card one set file carries, keyed by Scryfall printing id.
     * <p>The other half of what a balanced sheet needs. MTGJSON's sheets are uuid and weight
     * and nothing else, but the same file lists every card with its colors, so a set file is
     * its own color table exactly as it is its own identity bridge. Join several of these for
     * a set whose sheets reach into others.
     * <p>Written as the letters WUBRG in that order, so a card is one string rather than a
     * set, and colorless is the empty string.
     */
    public static Map<UUID, String> colors(JsonObject file) throws BoosterCodecException {
        JsonObject data = BoosterCodec.object(file, "data");
        Map<UUID, String> table = new LinkedHashMap<>();
        gatherColors(table, data, "cards");
        gatherColors(table, data, "tokens");
        return table;
    }

    /** Reads a set file using only the printings that same file carries. */
    public static Reading read(JsonObject file) throws BoosterCodecException {
        return read(file, printings(file), colors(file));
    }

    /**
     * Reads a set file, bridging card ids through the printings given.
     *
     * @param printings uuid to Scryfall printing id, from {@link #printings} over this file and
     *                  any other set file whose cards its sheets reach into
     */
    public static Reading read(JsonObject file, Map<String, UUID> printings)
            throws BoosterCodecException {
        return read(file, printings, colors(file));
    }

    /**
     * The same, with a color table for the sheets that are cut to balance them.
     *
     * @param colors Scryfall printing id to its color letters, from {@link #colors} over this
     *               file and any other whose cards its sheets reach into. A sheet whose cards
     *               are not in here cannot be balanced, and the reading says so.
     */
    public static Reading read(
            JsonObject file, Map<String, UUID> printings, Map<UUID, String> colors)
            throws BoosterCodecException {
        JsonObject data = BoosterCodec.object(file, "data");
        String setCode = BoosterCodec.string(data, "code").trim().toLowerCase(Locale.ROOT);
        Map<String, UUID> bridge = printings == null ? Map.of() : printings;

        List<String> notes = new ArrayList<>();
        Map<String, List<String>> shortKinds = new LinkedHashMap<>();
        Map<String, BoosterConfig> packs = new LinkedHashMap<>();

        JsonElement boosters = data.get("booster");
        if (boosters == null || boosters.isJsonNull()) {
            notes.add(setCode + " publishes no booster collation");
            return new Reading(setCode, packs, List.of(), notes);
        }
        if (!boosters.isJsonObject()) {
            throw new BoosterCodecException(setCode + ": 'booster' is not an object");
        }

        boolean onPaper = false;
        for (Map.Entry<String, JsonElement> entry : boosters.getAsJsonObject().entrySet()) {
            String kind = entry.getKey().trim().toLowerCase(Locale.ROOT);
            String where = setCode + " " + kind;
            if (!entry.getValue().isJsonObject()) {
                throw new BoosterCodecException(where + ": not an object");
            }
            JsonObject published = entry.getValue().getAsJsonObject();
            onPaper |= !isOnAScreen(kind);

            int before = notes.size();
            Map<String, BoosterSheet> sheets =
                    sheets(published, where, bridge, colors == null ? Map.of() : colors, notes);
            List<BoosterVariant> variants = variants(published, where);
            BoosterConfig config = new BoosterConfig(setCode, kind, sheets, variants);

            List<String> missing = config.whatIsMissing();
            if (!missing.isEmpty()) {
                notes.add(where + ": dropped, because its packs want sheets that could not be "
                        + "built here: " + missing);
            } else if (config.isUsable()) {
                packs.put(kind, config);
            } else {
                notes.add(where + ": dropped, because nothing in it can be opened");
            }
            if (notes.size() != before) {
                // Something went short in this kind, and the file says which other sets its
                // cards were printed in. That list is the answer to "what do I fetch next".
                shortKinds.put(kind, sourceSets(published));
            }
        }
        return new Reading(setCode, packs, worthFetching(setCode, shortKinds, onPaper), notes);
    }

    /** Which packs' sources are fetched first: the ordinary ones, and then the collector's. */
    private static final List<String> FETCHED_FIRST = List.of("play", "draft", "set", "collector");

    /**
     * The sets to go and fetch for the kinds that came up short, the ones worth most first.
     * <p>Whoever fetches them stops somewhere, and the file lists its kinds by name - which put
     * "promo" before "set". A modern promo pack draws on a dozen and more prerelease sets and the
     * set booster on two or three, so for every set from Zendikar Rising to Wilds of Eldraine the
     * promo pack had spent every fetch there was before The List was asked for, and the set booster,
     * which is what the shop sells and the world drops, was dropped for want of one sheet. So the
     * packs people buy are asked for first and the promo packs last.
     * <p>Nothing is fetched for a pack that is only opened in Arena, unless the whole set is one of
     * those. It is a pack no shop here sells and nothing drops, and one of them - Murders at Karlov
     * Manor's - reaches into thirty-four sets of several megabytes each.
     */
    private static List<String> worthFetching(
            String setCode, Map<String, List<String>> shortKinds, boolean onPaper) {
        List<String> kinds = new ArrayList<>(shortKinds.keySet());
        kinds.removeIf(kind -> onPaper && isOnAScreen(kind));
        kinds.sort(java.util.Comparator.comparingInt(MtgjsonCollation::fetchedAt));
        Set<String> sources = new LinkedHashSet<>();
        for (String kind : kinds) {
            for (String source : shortKinds.get(kind)) {
                if (!source.equalsIgnoreCase(setCode)) {
                    sources.add(source);
                }
            }
        }
        return List.copyOf(sources);
    }

    private static int fetchedAt(String kind) {
        int first = FETCHED_FIRST.indexOf(kind);
        if (first >= 0) {
            return first;
        }
        return kind.startsWith("promo") ? FETCHED_FIRST.size() + 1 : FETCHED_FIRST.size();
    }

    /** Whether a kind is one MTGJSON lists for a game on a screen: "arena", "play-arena", "mtgo". */
    private static boolean isOnAScreen(String kind) {
        return kind.contains("arena") || kind.contains("mtgo");
    }

    // ------------------------------------------------------------------ sheets

    private static Map<String, BoosterSheet> sheets(
            JsonObject published, String where, Map<String, UUID> bridge,
            Map<UUID, String> colors, List<String> notes)
            throws BoosterCodecException {
        Map<String, BoosterSheet> sheets = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry
                : BoosterCodec.object(published, "sheets", where).entrySet()) {
            String name = entry.getKey();
            String here = where + ", sheet '" + name + "'";
            if (!entry.getValue().isJsonObject()) {
                throw new BoosterCodecException(here + ": not an object");
            }
            JsonObject json = entry.getValue().getAsJsonObject();

            Map<UUID, Long> weights = new LinkedHashMap<>();
            long claimed = 0;
            int unbridged = 0;
            int cards = 0;
            for (Map.Entry<String, JsonElement> card
                    : BoosterCodec.object(json, "cards", here).entrySet()) {
                long weight = BoosterCodec.sheetWeight(card.getValue(), here + ", card "
                        + card.getKey());
                claimed += weight;
                cards++;
                UUID printing = bridge.get(card.getKey());
                if (printing == null) {
                    unbridged++;
                } else {
                    // Two of a set's uuids can name the same printing. Summed with the
                    // overflow checked, because a weight that wrapped round to a negative
                    // number would take a card off its own sheet without saying anything.
                    Long already = weights.get(printing);
                    if (already != null && already > Long.MAX_VALUE - weight) {
                        throw new BoosterCodecException(here + ": the weights on '"
                                + card.getKey() + "' are past counting");
                    }
                    weights.put(printing, already == null ? weight : already + weight);
                }
            }

            // The file says what its own cards add up to. If it is wrong about that, this is
            // reading something other than what it thinks it is, and every pack that comes out
            // would be wrong in a way no player could ever notice.
            long stated = stated(json, "totalWeight", here);
            if (stated != claimed) {
                throw new BoosterCodecException(here + ": card weights come to " + claimed
                        + " but the sheet says " + stated);
            }

            if (unbridged > 0) {
                notes.add(here + ": " + unbridged + " of " + cards
                        + " cards are printed in another set and were left off");
            }
            if (weights.isEmpty()) {
                notes.add(here + ": dropped, because none of its cards could be identified");
                continue;
            }
            boolean balanced = flag(json, "balanceColors");
            // Kept for every sheet, not only for the ones the set says to balance. Balancing
            // was the first thing that wanted them and for a while the only one, so they were
            // read only when it asked - which quietly meant that "what color is this sheet"
            // answered "none" for every sheet in every set that does not balance. That is the
            // question a product sold one color at a time is entirely made of: Jumpstart's
            // hundred and twenty-one sheets are each one color and not one of them is
            // balanced. See BoosterColors.
            Map<UUID, String> onThisSheet = new LinkedHashMap<>();
            for (UUID printing : weights.keySet()) {
                String letters = colors.get(printing);
                if (letters != null) {
                    onThisSheet.put(printing, letters);
                }
            }
            BoosterSheet sheet = new BoosterSheet(
                    name, flag(json, "foil"), flag(json, "allowDuplicates"),
                    flag(json, "fixed"), weights, balanced, onThisSheet);
            // Said only when it is true. A balanced sheet this can balance needs no note; one
            // it cannot - because a column of the five is empty, or because no colors were
            // read for its cards - is a sheet that opens differently from the printed one,
            // and an admin looking at a set that opens oddly has to be able to find that out.
            if (balanced && !ColorBalance.applies(sheet, ColorBalance.NEEDS_AT_LEAST)) {
                notes.add(here + ": colors are balanced in the real sheet and cannot be here,"
                        + " because " + (onThisSheet.isEmpty()
                        ? "no colors were read for its cards"
                        : "it has no cards of every color"));
            }
            sheets.put(name, sheet);
        }
        return sheets;
    }

    // ---------------------------------------------------------------- variants

    private static List<BoosterVariant> variants(JsonObject published, String where)
            throws BoosterCodecException {
        JsonArray boosters = BoosterCodec.array(published, "boosters", where);
        List<BoosterVariant> variants = new ArrayList<>();
        long claimed = 0;
        for (int index = 0; index < boosters.size(); index++) {
            String here = where + ", pack " + index;
            JsonElement element = boosters.get(index);
            if (!element.isJsonObject()) {
                throw new BoosterCodecException(here + ": not an object");
            }
            JsonObject json = element.getAsJsonObject();
            int weight = BoosterCodec.weight(json.get("weight"), here);
            claimed += weight;

            Map<String, Integer> slots = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> slot
                    : BoosterCodec.object(json, "contents", here).entrySet()) {
                slots.put(slot.getKey(), BoosterCodec.weight(slot.getValue(),
                        here + ", slot '" + slot.getKey() + "'"));
            }
            // Named by where it sits, because MTGJSON does not name arrangements and a number
            // that says which one it was beats a blank.
            variants.add(new BoosterVariant(String.valueOf(index), weight, slots));
        }
        long stated = stated(published, "boostersTotalWeight", where);
        if (stated != claimed) {
            throw new BoosterCodecException(where + ": pack weights come to " + claimed
                    + " but the set says " + stated);
        }
        return variants;
    }

    // ------------------------------------------------------------------- bits

    /** Every card's colors in one list of a set file, keyed by its Scryfall printing id. */
    private static void gatherColors(Map<UUID, String> into, JsonObject data, String field)
            throws BoosterCodecException {
        JsonElement element = data.get(field);
        if (element == null || element.isJsonNull()) {
            return;
        }
        if (!element.isJsonArray()) {
            throw new BoosterCodecException("'" + field + "' is not a list");
        }
        for (JsonElement each : element.getAsJsonArray()) {
            if (!each.isJsonObject()) {
                continue;
            }
            JsonObject card = each.getAsJsonObject();
            JsonElement identifiers = card.get("identifiers");
            if (identifiers == null || !identifiers.isJsonObject()) {
                continue;
            }
            JsonElement scryfall = identifiers.getAsJsonObject().get("scryfallId");
            if (scryfall == null || !scryfall.isJsonPrimitive()) {
                continue;
            }
            UUID printing;
            try {
                printing = UUID.fromString(scryfall.getAsString().trim());
            } catch (IllegalArgumentException notAUuid) {
                continue;
            }
            // Absent means colorless, and a land has the field absent rather than empty.
            // Written in WUBRG order whatever order the file used, so two cards of the same
            // colors are the same string.
            StringBuilder letters = new StringBuilder(ColorBalance.COLORS.length());
            JsonElement written = card.get("colors");
            if (written != null && written.isJsonArray()) {
                Set<String> said = new LinkedHashSet<>();
                for (JsonElement letter : written.getAsJsonArray()) {
                    if (letter.isJsonPrimitive()) {
                        said.add(letter.getAsString().trim().toUpperCase(Locale.ROOT));
                    }
                }
                for (int index = 0; index < ColorBalance.COLORS.length(); index++) {
                    String color = String.valueOf(ColorBalance.COLORS.charAt(index));
                    if (said.contains(color)) {
                        letters.append(color);
                    }
                }
            }
            into.put(printing, letters.toString());
        }
    }

    private static void gather(Map<String, UUID> into, JsonObject data, String field)
            throws BoosterCodecException {
        JsonElement element = data.get(field);
        if (element == null || element.isJsonNull()) {
            return;
        }
        if (!element.isJsonArray()) {
            throw new BoosterCodecException("'" + field + "' is not a list");
        }
        for (JsonElement each : element.getAsJsonArray()) {
            if (!each.isJsonObject()) {
                continue;
            }
            JsonObject card = each.getAsJsonObject();
            JsonElement uuid = card.get("uuid");
            JsonElement identifiers = card.get("identifiers");
            if (uuid == null || !uuid.isJsonPrimitive() || identifiers == null
                    || !identifiers.isJsonObject()) {
                continue;
            }
            JsonElement scryfall = identifiers.getAsJsonObject().get("scryfallId");
            if (scryfall == null || !scryfall.isJsonPrimitive()) {
                continue;
            }
            try {
                into.put(uuid.getAsString(), UUID.fromString(scryfall.getAsString().trim()));
            } catch (IllegalArgumentException notAUuid) {
                // A card whose Scryfall id is unreadable is a card this cannot name. Left out
                // of the bridge, which is exactly the case the reading already reports.
            }
        }
    }

    /**
     * The sets a kind of pack draws its cards from, as the file names them.
     * <p>Published per kind and authoritative: a set booster that reaches into The List says
     * so here, which is a better answer to "what is missing" than working it out backwards
     * from the ids that could not be bridged.
     */
    private static List<String> sourceSets(JsonObject published) {
        JsonElement element = published.get("sourceSetCodes");
        if (element == null || !element.isJsonArray()) {
            return List.of();
        }
        List<String> codes = new ArrayList<>();
        for (JsonElement each : element.getAsJsonArray()) {
            if (each.isJsonPrimitive() && !each.getAsString().isBlank()) {
                codes.add(each.getAsString().trim());
            }
        }
        return codes;
    }

    private static long stated(JsonObject json, String field, String where)
            throws BoosterCodecException {
        JsonElement element = json.get(field);
        if (element == null || !element.isJsonPrimitive()
                || !element.getAsJsonPrimitive().isNumber()) {
            throw new BoosterCodecException(where + ": '" + field + "' is missing or not a number");
        }
        return element.getAsLong();
    }

    /** Absent means false, which is what leaves a plain sheet needing none of these lines. */
    private static boolean flag(JsonObject json, String field) {
        JsonElement element = json.get(field);
        return element != null && element.isJsonPrimitive()
                && element.getAsJsonPrimitive().isBoolean() && element.getAsBoolean();
    }
}
