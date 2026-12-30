package dev.gathering.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.gathering.Gathering;
import dev.gathering.core.card.SetCode;
import dev.gathering.core.net.RetryWaits;
import dev.gathering.core.svg.SetSymbol;
import dev.gathering.core.svg.SvgException;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Set symbols, fetched by this client from Scryfall and drawn at whatever size and color a
 * pack needs.
 * <p>The same architecture as card art next door and for the same reason: the mod ships no
 * pictures of any set, never relays them over its own network, and never asks a server for
 * one. Every client goes and gets the symbol itself.
 * <p>Two things are different from card art, and both make this simpler. A symbol is shapes
 * rather than pixels, so one download serves every size: what is kept is the outline, and a
 * texture is drawn from it whenever a size or a color is first wanted. And there are a
 * handful of sets in play at once rather than hundreds of cards, so nothing here needs an
 * eviction policy that card art cannot do without.
 * <p>Never fetches, reads or rasterizes on the render thread. Only the upload comes back to
 * the client thread, because that is where a texture may be registered.
 * <p>Client-only. Nothing on a server may reference this class.
 */
public final class ClientSetSymbols {

    /** Where the symbols live. Built from a checked set code, never from anything relayed. */
    private static final String SYMBOLS = "https://svgs.scryfall.io/sets/";

    private static final String CACHE_DIRECTORY = "symbol-cache";
    private static final Duration TIMEOUT = Duration.ofSeconds(15);

    /** A symbol file is a couple of kilobytes. Anything this size is not one. */
    private static final int MOST_BYTES = 2 * 1024 * 1024;

    private static final Logger LOGGER = LoggerFactory.getLogger("Gathering");
    private static final ClientSetSymbols INSTANCE = new ClientSetSymbols();

    private final ExecutorService fetchers =
            Executors.newFixedThreadPool(1, daemonThreads("gathering-set-symbols"));
    private final HttpClient http = AllowedFetch.client(TIMEOUT);

    /** The outlines, once read. Written from a fetcher, read from the render thread. */
    private final Map<String, SetSymbol> outlines = new ConcurrentHashMap<>();

    /**
     * Textures already drawn, by set, color and size. Client thread only.
     * <p>Bounded, and thrown away whole rather than one at a time when it fills. A symbol is
     * a few kilobytes and there are a handful in play, so this is a backstop against a
     * session that wanders through hundreds of sets rather than a working eviction policy -
     * and redrawing one costs nothing, because the outline it is drawn from is still here.
     */
    private final Map<String, ResourceLocation> drawn = new java.util.LinkedHashMap<>(16, 0.75f, true);

    /** As many drawn symbols as are kept before the lot are released and drawn again. */
    private static final int MOST_DRAWN = 64;

    /** Sizes and colors that would not draw. Client thread only, like {@link #drawn}. */
    private final Set<String> undrawable = new java.util.HashSet<>();

    private final Set<String> inFlight = ConcurrentHashMap.newKeySet();

    /** Sets with no symbol to be had: not there, or not a symbol. Never merely a fetch that went wrong. */
    private final Set<String> failed = ConcurrentHashMap.newKeySet();

    /**
     * Sets whose fetch went wrong in a way that might not go wrong next time, on the card art's own terms.
     * <p>Every failure used to be final, so one dropped connection - or a client opened before its
     * network was up - left that set's packs with no symbol on them until the game was restarted.
     */
    private final RetryWaits waiting =
            new RetryWaits(ClientCardImages.FIRST_RETRY_MILLIS, ClientCardImages.MOST_ATTEMPTS);
    private final AtomicInteger textureCounter = new AtomicInteger();

    private String userAgent = Gathering.MOD_NAME + " (Minecraft client)";

    private ClientSetSymbols() {
    }

    public static ClientSetSymbols get() {
        return INSTANCE;
    }

    /** Set once at client init so fetches identify themselves, as the guidelines ask. */
    public void identifyAs(String agent) {
        this.userAgent = agent;
    }

    /**
     * What a caller asked for, exactly as they asked it, so the same call is one map lookup.
     * <p>Keyed on the unchecked code, because checking it is part of what this avoids. Nothing is
     * put here that has not been through the check on the slow path below.
     */
    private record Ready(String setCode, int color, int size) {
    }

    /** Answers for calls that have been made before, which on a steady frame is all of them. */
    private final Map<Ready, String> ready = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The symbol for a set, in this color and this many pixels across, if it is ready.
     * <p>Returns empty and starts fetching otherwise, so a caller draws a plain wrapper this
     * frame and a wrapper with a symbol on it a moment later. Never blocks.
     *
     * @param color packed ARGB; the symbol is a silhouette and this is what it is printed in
     */
    public Optional<ResourceLocation> symbol(String setCode, int color, int size) {
        // The ready answer first, on the key the caller can hand in unchanged. This is asked every
        // frame for every pack in view, and it was spending a trim, a lowercase, an Optional and a
        // three-part string concatenation to build a key, before looking anything up with it - five
        // allocations to re-ask a question whose answer was already sitting there.
        Ready asking = new Ready(setCode, color, size);
        String readyKey = ready.get(asking);
        if (readyKey != null) {
            // Through the drawn map rather than around it, so asking for a symbol counts as using it
            // and the one given up when the cache is full is the one used longest ago.
            ResourceLocation alreadyDrawn = drawn.get(readyKey);
            if (alreadyDrawn != null) {
                return Optional.of(alreadyDrawn);
            }
            ready.remove(asking);
        }
        String code = checked(setCode);
        if (code == null || failed.contains(code)) {
            return Optional.empty();
        }
        String key = code + "/" + Integer.toHexString(color) + "/" + size;
        if (undrawable.contains(key)) {
            return Optional.empty();
        }
        ResourceLocation alreadyThere = drawn.get(key);
        if (alreadyThere != null) {
            ready.put(asking, key);
            return Optional.of(alreadyThere);
        }
        SetSymbol outline = outlines.get(code);
        if (outline == null) {
            if (!waiting.isWaiting(code, System.currentTimeMillis()) && inFlight.add(code)) {
                fetchers.execute(() -> fetch(code));
            }
            return Optional.empty();
        }
        return draw(key, outline, color, size);
    }

    /** Whether this set has been tried and will not be tried again this session. */
    public boolean hasFailed(String setCode) {
        String code = checked(setCode);
        return code != null && failed.contains(code);
    }

    // ----------------------------------------------------------------- fetch

    private void fetch(String code) {
        try {
            Fetched came = readCached(code).map(svg -> new Fetched(svg, false)).orElseGet(() -> download(code));
            if (came.svg() == null || came.svg().isBlank()) {
                if (!came.worthRetrying() || !waiting.failed(code, System.currentTimeMillis())) {
                    failed.add(code);
                }
                return;
            }
            outlines.put(code, SetSymbol.read(came.svg()));
            waiting.forget(code);
        } catch (SvgException | RuntimeException notASymbol) {
            // One line per set rather than a flood: a set whose symbol cannot be read is not
            // tried again this session. The cached file goes with it, so a restart tries the
            // network again rather than reading the same unreadable bytes for ever.
            LOGGER.warn("Could not read the set symbol for {}: {}", code, notASymbol.toString());
            discardCached(code);
            failed.add(code);
        } finally {
            inFlight.remove(code);
        }
    }

    /** What came back, and whether asking again could ever give a different answer. */
    private record Fetched(String svg, boolean worthRetrying) {

        static final Fetched GONE = new Fetched(null, false);
        static final Fetched LATER = new Fetched(null, true);
    }

    private Fetched download(String code) {
        try {
            HttpResponse<java.io.InputStream> response =
                    AllowedFetch.get(http, SYMBOLS + code + ".svg", userAgent, "image/svg+xml", TIMEOUT);
            String body;
            // Given up on when it stops arriving. There is one fetcher for every symbol, and the timeout
            // above lasts until the reply starts - so one download that went quiet halfway left every
            // set's symbol blank for the rest of the session.
            try (java.io.InputStream in = dev.gathering.core.net.ReadDeadline.wrap(response.body(), TIMEOUT)) {
                int status = response.statusCode();
                if (status != 200) {
                    LOGGER.warn("The symbol for {} came back as HTTP {}", code, status);
                    // Only "it is not there" is final, as it is for card art.
                    return status == 404 || status == 410 ? Fetched.GONE : Fetched.LATER;
                }
                // Read up to a symbol's worth, never a body with no end to it.
                byte[] bytes = in.readNBytes(MOST_BYTES + 1);
                if (bytes.length > MOST_BYTES) {
                    LOGGER.warn("The symbol for {} came back far too large to be one", code);
                    return Fetched.GONE;
                }
                body = new String(bytes, StandardCharsets.UTF_8);
            }
            if (body == null || body.isBlank()) {
                // Not written to the cache: an empty file there was read back as the symbol
                // on every later launch, and the set stayed blank for good.
                LOGGER.warn("The symbol for {} came back empty", code);
                return Fetched.LATER;
            }
            if (body.length() > MOST_BYTES) {
                LOGGER.warn("The symbol for {} came back far too large to be one", code);
                return Fetched.GONE;
            }
            writeCache(code, body);
            return new Fetched(body, false);
        } catch (IOException couldNotFetch) {
            LOGGER.warn("Could not fetch the set symbol for {}: {}", code, couldNotFetch.toString());
            return Fetched.LATER;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Fetched.LATER;
        }
    }

    // ------------------------------------------------------------------ draw

    /** Client thread only: registering a texture touches GL. */
    private Optional<ResourceLocation> draw(String key, SetSymbol outline, int color, int size) {
        int across = Math.max(1, size);
        NativeImage image = null;
        try {
            byte[] mask = outline.mask(across);
            image = new NativeImage(NativeImage.Format.RGBA, across, across, false);
            int red = (color >> 16) & 0xFF;
            int green = (color >> 8) & 0xFF;
            int blue = color & 0xFF;
            int tint = (color >>> 24) & 0xFF;
            for (int y = 0; y < across; y++) {
                for (int x = 0; x < across; x++) {
                    int alpha = (mask[y * across + x] & 0xFF) * tint / 255;
                    // NativeImage packs ABGR, not ARGB.
                    image.setPixelRGBA(x, y, (alpha << 24) | (blue << 16) | (green << 8) | red);
                }
            }
            if (drawn.size() >= MOST_DRAWN) {
                // One given up, the one used longest ago. The whole cache used to go at once, in the
                // middle of a frame - releasing a texture a pack drawn earlier in that frame had
                // already been handed to draw with.
                var eldest = drawn.entrySet().iterator().next();
                Minecraft.getInstance().getTextureManager().release(eldest.getValue());
                String gone = eldest.getKey();
                drawn.remove(gone);
                ready.values().removeIf(gone::equals);
            }
            ResourceLocation id = Gathering.id("set_symbol/" + textureCounter.incrementAndGet());
            DynamicTexture texture = new DynamicTexture(image);
            image = null;
            Minecraft.getInstance().getTextureManager().register(id, texture);
            drawn.put(key, id);
            return Optional.of(id);
        } catch (SvgException | RuntimeException couldNotDraw) {
            // Remembered, because this is the render thread: without it a symbol that will
            // not rasterize is rasterized again on every frame the pack is on screen, for
            // the whole session.
            LOGGER.warn("Could not draw the set symbol {}: {}", key, couldNotDraw.toString());
            undrawable.add(key);
            return Optional.empty();
        } finally {
            // Still ours only if it never became a texture, which then owns it. A symbol whose
            // registration threw kept its native memory for the rest of the session.
            if (image != null) {
                image.close();
            }
        }
    }

    // ----------------------------------------------------------------- cache

    private Optional<String> readCached(String code) {
        Path file = cacheFile(code);
        if (file == null || !Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException unreadable) {
            return Optional.empty();
        }
    }

    private void discardCached(String code) {
        Path file = cacheFile(code);
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException couldNotDelete) {
            LOGGER.debug("Could not discard the cached set symbol for {}", code, couldNotDelete);
        }
    }

    private void writeCache(String code, String svg) {
        Path file = cacheFile(code);
        if (file == null || svg == null) {
            return;
        }
        try {
            Files.createDirectories(file.getParent());
            // Written beside and moved into place. A client killed part way through a write
            // would otherwise leave half a symbol on disk, and half a symbol reads as a
            // symbol that will not parse - for good, because a set is only tried once.
            Path beside = Files.createTempFile(file.getParent(), code + "-", ".part");
            try {
                Files.writeString(beside, svg, StandardCharsets.UTF_8);
                Files.move(beside, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(beside);
            }
        } catch (IOException couldNotWrite) {
            // A cache we cannot write is slower, not broken.
            LOGGER.debug("Could not cache the set symbol for {}", code, couldNotWrite);
        }
    }

    private Path cacheFile(String code) {
        return Minecraft.getInstance().gameDirectory.toPath()
                .resolve(Gathering.MOD_ID)
                .resolve(CACHE_DIRECTORY)
                .resolve(code + ".svg");
    }

    /** A set code, or null. What counts as one is {@link SetCode}'s to say, in one place. */
    private static String checked(String setCode) {
        return SetCode.of(setCode).orElse(null);
    }

    private static java.util.concurrent.ThreadFactory daemonThreads(String name) {
        return runnable -> {
            Thread thread = new Thread(runnable, name);
            thread.setDaemon(true);
            return thread;
        };
    }
}
