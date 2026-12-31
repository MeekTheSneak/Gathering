package dev.gathering.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.gui.GuiMetadataSection;
import net.minecraft.client.resources.metadata.gui.GuiSpriteScaling;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;

/**
 * Every rectangle the mod draws, as art rather than as arithmetic.
 * <p>Nothing in this mod paints a colored box. A panel, a scrim, a tint over a tapped card, a
 * progress bar, the ring round the card under the cursor - each one is a PNG under
 * {@code assets/gathering/textures/gui/sprites/<theme>/}, with a {@code .mcmeta} beside it
 * saying how it stretches. That is the difference between a look somebody can change and a
 * look somebody would have to recompile: repaint the file and the screens change.
 * <p>A {@linkplain GuiTheme theme} is one folder of those files. Screens name an
 * {@link Element}; this decides which folder it comes out of. A theme that has not drawn an
 * element inherits it from {@link GuiTheme#DEFAULT}, so a resource pack can repaint six things
 * and leave the other forty-nine alone - and so a theme can never be half-drawn on screen.
 * <p>Colors live in the PNGs, not here. The one exception is where a color is genuinely data
 * rather than decoration - the light a booster's rarity glows, the ring the pack's own color
 * draws - and those go through {@link #draw(GuiGraphicsExtractor, Element, int, int, int, int, int)},
 * which tints a neutral sprite. A theme still owns that element's shape and weight.
 * <p>Client thread only.
 */
public final class GatheringSprites {

    /**
     * Every drawn element there is.
     * <p>Kept in step with {@code tools/gui_art.py}, which paints them, by
     * {@code tools/spritecheck.py}, which fails the build if either grows an element the
     * other does not have.
     */
    public enum Element {
        /** The standard raised panel: the background of a screen or a section of one. */
        PANEL("panel"),
        /** A recessed well, for text areas, card slots and scrolling lists. */
        PANEL_INSET("panel_inset"),
        /** Selection and hover on a row of a list. */
        ROW_HIGHLIGHT("row_highlight"),
        /** The decklist backdrop: flush left, tapering right. Stretched; the taper is the shape. */
        DECK_PANEL("deck_panel"),
        /** The channel a scrollbar runs down. */
        SCROLL_TRACK("scroll_track"),
        /** And the part of it that moves. */
        SCROLL_THUMB("scroll_thumb"),
        /** A button, at rest. */
        BUTTON("button"),
        /** The same button with the cursor on it, or the keyboard focus. */
        BUTTON_HOVER("button_hover"),
        /** And one that will not do anything, which has to look like it will not. */
        BUTTON_OFF("button_off"),
        /** And one with the mouse held down on it, which dips the way a real key does. */
        BUTTON_DOWN("button_down"),

        /**
         * The four directions, as shapes.
         * <p>Blitted at {@link #ARROW} pixels square in the middle of a button rather than
         * stretched to fit it: an arrow is what is written on the button, and a triangle
         * scaled to a twenty-four by eighteen box is a triangle nobody drew.
         */
        ARROW_LEFT("arrow_left"),
        ARROW_RIGHT("arrow_right"),
        ARROW_UP("arrow_up"),
        ARROW_DOWN("arrow_down"),

        /**
         * Over the board, when a sub-screen is open on top of it.
         * <p>Enough to push the board back behind the screen in front of it, not enough to
         * hide it: a graveyard read mid-turn should be a box with the game behind it rather
         * than a room somebody has walked into.
         */
        SCREEN_SCRIM("screen_scrim"),
        /** Behind a full screen of its own: the collection, the trade window. */
        SCREEN_BACKDROP("screen_backdrop"),
        /** Behind a booster being opened. */
        PACK_BACKDROP("pack_backdrop"),
        /** Behind the set-completion list. */
        SETS_BACKDROP("sets_backdrop"),
        /**
         * Behind a card held up full screen.
         * <p>Darker than the one a small panel sits on. Nothing behind it is being read -
         * that is the whole reason that form exists - and a card is a picture, which needs
         * the room around it to be quiet before it looks like anything.
         */
        INSPECT_BACKDROP("inspect_backdrop"),

        /** The table top itself, under everything. */
        TABLE_FELT("table_felt"),
        /** Somebody's half of the table. Lighter than the felt, so it reads as their space. */
        SEAT_MAT("seat_mat"),
        /** Your own half of it, in the accent, so your board is the one you find first. */
        SEAT_MAT_MINE("seat_mat_mine"),
        /** The line across a mat marking off the row nearest its player. */
        SEAT_DIVIDER("seat_divider"),
        /** Round a zone or a group of slots: a marking on the mat, not a piece of interface. */
        ZONE_BORDER("zone_border", WhenCramped.LEFT_OFF),
        /**
         * Round somebody's half of the table, and round the controls that belong to it.
         * <p>Drawn in the seat's own color, which is what makes four identical rectangles
         * four boards - so this one is painted neutral and tinted, unlike everything else
         * here, whose color is the artist's.
         */
        SEAT_RING("seat_ring", WhenCramped.LEFT_OFF),
        /** Round whatever the cursor is on. */
        FOCUS_RING("focus_ring", WhenCramped.LEFT_OFF),
        /** Round something merely pointed at, in the quieter of the two. */
        HOVER_RING("hover_ring", WhenCramped.LEFT_OFF),
        /** Round a button that is switched on. Thicker: it has to read against a button's own edge. */
        CHOSEN_RING("chosen_ring", WhenCramped.LEFT_OFF),
        /** The rubber band dragged out to pick several cards at once. */
        SELECT_BOX("select_box", WhenCramped.LEFT_OFF),
        /**
         * The pile a card is being dragged at.
         * <p>Drawn behind the slot rather than over it, so whatever is already sitting there
         * stays readable: the question being answered is "which box", and the box is the
         * thing that has to change. Two rings and a wash rather than one thin line, because
         * this is answering "which of five" among slots that all have borders already.
         */
        AIMED_PILE("aimed_pile", WhenCramped.LEFT_OFF),
        /** Under a life total, so it reads against the table rather than into it. */
        LIFE_BACKING("life_backing"),
        /** Behind what the table has been saying. Quiet: it is not part of the board. */
        TALK_BACKDROP("talk_backdrop"),
        /** Behind the line being typed to it. */
        TALK_TYPING("talk_typing"),
        /** Under the number on a pile, saying how many cards are in it. */
        PILE_BADGE("pile_badge"),
        /**
         * Across a hand that is open to somebody.
         * <p>Warm against the board's greens and cools, because it is the same kind of fact
         * as a power and toughness somebody typed: a thing a person did on purpose. It has to
         * be the one warm thing at the bottom of the window or it is not a warning.
         */
        EXPOSED_BAND("exposed_band"),
        /**
         * Under one line of a card's counters.
         * <p>Darker than the tints used elsewhere, because this one lands wherever a card's
         * rules box happens to be light, and pale text on pale card stock is text nobody
         * reads at a glance - which for the number saying how big a creature is now is the
         * whole point.
         */
        COUNTER_BAND("counter_band"),
        /** Under a commander's tax, which is written over card art rather than empty felt. */
        TAX_BACKING("tax_backing"),
        /** The same under the cursor: darker still, so a button looks like one. */
        TAX_LIT("tax_lit"),
        /** Under a number written over card art. */
        GHOST_TINT("ghost_tint"),

        /**
         * The two edges a card lying on the felt casts.
         * <p>Nothing here has thickness, so without it a card lying across another one is two
         * flat pictures sharing an edge and you cannot tell which is on top. A contact shadow
         * rather than a drop shadow, which is the difference between a card lying on the felt
         * and a card hovering over it: what a card resting on a table casts is a hard line
         * right where its edge meets the cloth, one pixel, no daylight under it, and dark to
         * make up for being thin.
         */
        CARD_SHADOW("card_shadow"),
        /**
         * The shadow a card held over the table casts on it.
         * <p>Softer and wider than the line a resting card casts, because it is further away,
         * and the whole footprint rather than an edge, because it is doing a second job: it
         * is where the card will come down. A drag that shows nothing until it is let go asks
         * the player to aim at something they cannot see.
         */
        CARD_CAST("card_cast"),
        /**
         * The outline of where a held card would land.
         * <p>The same amber {@link #DRAG_LANDING} uses in the scry box, because it is the
         * same sentence: this is where the thing in your hand goes if you let go now.
         */
        CARD_FOOTPRINT("card_footprint", WhenCramped.LEFT_OFF),
        /** Over a tapped card. */
        TAPPED_TINT("tapped_tint"),
        /**
         * Over a card that will not untap.
         * <p>A pale blue wash, with the rime of {@link #FROZEN_EDGE} caked along the top and
         * bottom rather than a ring round the whole card - because a ring is what the cursor
         * draws. Nearly white, so it separates from the cursor's accent as well as from the
         * warm gold of a written power and toughness: three marks on one card have to be
         * three things or a player reads them as one.
         */
        FROZEN_TINT("frozen_tint"),
        /** And the rime along its top and bottom. */
        FROZEN_EDGE("frozen_edge"),
        /** Under a note written across a card. */
        NAME_BACKDROP("name_backdrop"),
        /** Where art has not arrived yet. */
        CARD_PLACEHOLDER("card_placeholder"),
        /**
         * Under a written power and toughness.
         * <p>Warm rather than the cool gray the rest of the board uses, because it is the one
         * number on a card somebody put there by hand, and the difference between "printed"
         * and "we agreed this" should be visible from across the table.
         */
        STRENGTH_BADGE("strength_badge"),
        /** Blank card stock, for a card somebody wrote themselves. */
        PAPER_BLANK("paper_blank"),
        /** The same stock in an emblem's colors. */
        PAPER_EMBLEM("paper_emblem"),

        /** Every other row of a long list, so the eye can follow one across. */
        ROW_ODD("row_odd"),
        /** The row under the cursor. */
        ROW_HOVER("row_hover"),
        /** The line between groups of a menu. */
        MENU_RULE("menu_rule"),
        /** Over a card that has been chosen, so a pick of two reads at a glance. */
        CHOSEN_FILL("chosen_fill"),
        /** The bar marking the gap a dragged card would drop into. */
        DRAG_LANDING("drag_landing"),
        /**
         * Over a card the player has said they do not want on top.
         * <p>Grayed rather than moved: a card that jumped to another row every time somebody
         * changed their mind would make a scry of three a puzzle about where things went.
         */
        SENT_AWAY("sent_away"),
        /** Under a filter that is switched on. */
        FILTER_ON("filter_on"),
        /** Beside a card somebody is chasing, wherever that card is shown. */
        WANTED_MARK("wanted_mark"),

        /** The torn edge of a booster wrapper. */
        PACK_WRAPPER_EDGE("pack_wrapper_edge"),
        /** One mote of the light coming out of it. Tinted by the product's own color. */
        PACK_SPARK("pack_spark"),
        /**
         * Round the card a pack was opened for.
         * <p>Yellow for a rare, orange for a mythic, which is the whole point of it - so this
         * is the second of the two neutral sprites, painted white and tinted like
         * {@link #SEAT_RING}.
         */
        RARITY_RING("rarity_ring", WhenCramped.LEFT_OFF),

        /**
         * Five frames of a dashed ring with the lit dash traveling round it, cut off
         * BDragon1727's sheet, for a card whose art has not arrived.
         * <p>Frames rather than one sprite turned by the renderer: rotating pixel art by
         * anything but a right angle resamples it. Pick one with {@link #spinner}.
         */
        SPINNER_0("spinner_0"),
        SPINNER_1("spinner_1"),
        SPINNER_2("spinner_2"),
        SPINNER_3("spinner_3"),
        SPINNER_4("spinner_4"),

        /**
         * How far there is to go, and how far it has got.
         * <p>A hollow box with its ends cut on the diagonal, and a solid bar that runs
         * inside it - cut off BDragon1727's sheet, so the fill is drawn inside the track's
         * wall rather than over the top of it.
         */
        BAR_TRACK("bar_track"),
        /** How far it has got. */
        BAR_FILL("bar_fill"),
        /** And how it looks when it is all the way, which is a set somebody finished. */
        BAR_DONE("bar_done"),

        /**
         * A box of pips that fill one at a time: two caps, a lit cell and a dim one.
         * <p>In pieces rather than whole, because a match is best of one, three or five and
         * a nine-slice cannot repeat a cell - its middle stretches, and five pips stretched
         * would be one long smudge. Drawn with {@link #pips}.
         */
        PIP_LEFT("pip_left"),
        PIP_FULL("pip_full"),
        PIP_EMPTY("pip_empty"),
        PIP_RIGHT("pip_right"),

        /**
         * A mana curve's columns, which are the same idea standing up.
         * <p>Their own elements rather than the bar's, because his bar only reads one way
         * round: the shear leans and the light runs along the top. These are the mod's own,
         * built to be drawn either way.
         */
        CURVE_TRACK("curve_track"),
        CURVE_FILL("curve_fill");

        /** What an element does when its box has no room left for its border. */
        public enum WhenCramped {
            /**
             * Drawn as one squashed picture instead of a frame round a middle.
             * <p>For an element that <em>is</em> the surface. A mat left off is a seat with no
             * board under it, and a mat nine-sliced into a box too small for its border is a
             * smear of corners - so it is stretched instead, which is the picture somebody
             * painted, made small.
             */
            SQUASHED,
            /**
             * Left off.
             * <p>For a marking over something else. A zone's outline smeared into its own
             * corners reads as a fault; the same zone as a clean dark recess reads as a zone.
             */
            LEFT_OFF
        }

        private final String name;
        private final WhenCramped cramped;

        Element(String name) {
            this(name, WhenCramped.SQUASHED);
        }

        /**
         * An element that is a line round something else rather than a surface of its own.
         * <p>Which matters only where there is no room for its border, and only for art that
         * has one - what that border is is the artist's, and is read off the sprite as it is
         * drawn rather than written down here, because four of the fourteen shipped looks
         * draw a panel at sixteen pixels where the other ten draw it at eight.
         */
        Element(String name, WhenCramped cramped) {
            this.name = name;
            this.cramped = cramped;
        }

        /** The file name this element is painted in, the same in every theme. */
        public String fileName() {
            return name;
        }

        /** What this one does in a box with no room for its border. */
        public WhenCramped whenCramped() {
            return cramped;
        }

        /** Every element, once. {@code values()} clones its array and this is walked per theme. */
        private static final Element[] ALL = values();

        /** Every element, for anything that has to walk them. Do not modify. */
        public static Element[] all() {
            return ALL;
        }
    }

    private GatheringSprites() {
    }

    /**
     * Which file an element is coming out of right now.
     * <p>The theme in force, unless it has not drawn this one, in which case the default
     * theme's. Resolved on every call rather than remembered: the answer changes when a
     * resource pack is added or removed, and both the lookup and the comparison are cheaper
     * than the draw call that follows. Nothing is allocated - every file name a theme could
     * name was worked out when the theme was read.
     */
    public static Identifier of(Element element) {
        GuiTheme theme = GuiThemes.active();
        Identifier wanted = theme.spriteOf(element);
        if (theme.id().equals(GuiThemes.DEFAULT)) {
            return wanted;
        }
        Minecraft client = Minecraft.getInstance();
        if (client == null) {
            return wanted;
        }
        // Null rather than the missing sprite before the atlas has been stitched, which is
        // not a state a screen can draw in - but this is asked once per drawn rectangle and
        // an exception here would take the whole frame down rather than one panel with it.
        TextureAtlasSprite drawn = atlas(client).getSprite(wanted);
        if (drawn == null
                || drawn.contents().name().equals(MissingTextureAtlasSprite.getLocation())) {
            // Straight to the default theme. By name, this built the default's id as a string and
            // then compared every theme's id as a string against it, for every rectangle a theme had
            // not painted, every frame.
            return GuiThemes.fallback().spriteOf(element);
        }
        return wanted;
    }

    /** Draws one element into a box. */
    public static void draw(GuiGraphicsExtractor graphics, Element element, int x, int y, int width, int height) {
        draw(graphics, element, x, y, width, height, 0xFFFFFFFF);
    }

    /**
     * Draws one element into a box, in a color the game worked out rather than the artist.
     * <p>For the few things whose color is information - the light a booster's rarity gives
     * off, the ring in a product's own color. Everything else takes its color from its PNG,
     * which is the point of this class.
     *
     * @param color 0xAARRGGBB
     */
    public static void draw(
            GuiGraphicsExtractor graphics, Element element, int x, int y, int width, int height, int color) {
        if (width <= 0 || height <= 0) {
            return;
        }
        Identifier sprite = of(element);
        // Resolved once and passed along. Everything here wants the same stitched sprite, and
        // this runs for every rectangle on every frame of a screen that may have two hundred
        // of them.
        TextureAtlasSprite drawn = drawn(sprite);
        if (drawn == null) {
            // Before the atlas has one: the game's own path, which knows what to draw instead.
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, width, height, color);
            return;
        }
        if (hasRoomForItsBorder(drawn, width, height)) {
            // The same picture the game's blitSprite draws, handed over as one piece of the screen
            // rather than nine. The frames were the flat board's lag, and not the cards. See
            // OneCallSprites and SpriteTiles.
            OneCallSprites.blit(graphics, drawn, x, y, width, height, color);
            return;
        }
        if (element.whenCramped() == Element.WhenCramped.LEFT_OFF) {
            return;
        }
        noteCramped(element, width, height);
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, drawn, x, y, width, height, color);
    }

    /**
     * Every element the scripted client has seen drawn too small for its own frame, and how small.
     * <p>Below the size its border needs, a framed sprite is squashed whole into the box instead -
     * the picture made small rather than the picture torn up, which is the better of the two bad
     * answers but is still not what anybody painted. The owner reported it as textures being
     * stretched and squished.
     * <p>Ninety-six places draw a panel and reading them all is not a check. So the draw itself says
     * when it happens, the scripted tour plays through every screen the mod has, and what it
     * collected is a list of boxes to make bigger. Kept only while the tour is running: a switch the
     * game never sets costs a branch that is never taken.
     */
    // Filled only while the scripted tour is running - the game itself never turns it on - and what
    // it holds is the name of a GUI element and a size, which belongs to the art rather than to any
    // world or player. A tour is one run of the client from the title screen, and the list is
    // emptied when that tour arms it.
    // statecheck: nothing here outlives anything; it is a tour's own notes about the art.
    private static final java.util.Map<String, String> CRAMPED = new java.util.TreeMap<>();

    private static boolean watchingForCramped;

    /** Starts collecting, for the scripted client. */
    public static void watchForCramped() {
        watchingForCramped = true;
        CRAMPED.clear();
    }

    /** What has been drawn too small since, as "element: how small", one line each. */
    public static java.util.List<String> crampedSoFar() {
        synchronized (CRAMPED) {
            return CRAMPED.entrySet().stream().map(seen -> seen.getKey() + " " + seen.getValue()).toList();
        }
    }

    private static void noteCramped(Element element, int width, int height) {
        if (!watchingForCramped) {
            return;
        }
        // Once per element; the second one costs a map lookup. Walking the stack is dear and "only
        // while a tour is on" turned out not to be the bound it reads as - a cramped element is
        // usually cramped in every frame it is drawn in, so a tour walked the stack sixty times a
        // second for its whole run. Found while measuring something else, in a number that was
        // never a player's.
        synchronized (CRAMPED) {
            if (CRAMPED.containsKey(element.name())) {
                return;
            }
        }
        String from = "";
        for (StackTraceElement at : Thread.currentThread().getStackTrace()) {
            if (at.getClassName().startsWith("dev.gathering.")
                    && !at.getClassName().endsWith("GatheringSprites")) {
                from = " from " + at.getClassName().substring(at.getClassName().lastIndexOf('.') + 1)
                        + ":" + at.getLineNumber();
                break;
            }
        }
        synchronized (CRAMPED) {
            CRAMPED.put(element.name(), "drawn " + width + " by " + height + from);
        }
    }

    /**
     * How far in from this element's edge writing should start.
     * <p>A fixed four pixels was chosen against the panel this mod paints itself, whose drawn frame
     * is three pixels thick. The four looks built around a frame somebody else drew declare a border
     * twice as thick and draw about seven pixels of it, so writing four pixels in sat on the frame -
     * which the owner reported of the pop-up notice and the table's own right-click menu on Ember.
     * <p>Half the declared border and a little, because that is about what these frames actually
     * draw: three of basic's eight, seven of Ember's sixteen. Never less than the four it was, so no
     * look ends up tighter than before.
     */
    public static int textInsetFor(Element element) {
        TextureAtlasSprite drawn = drawn(of(element));
        GuiSpriteScaling.NineSlice nine = drawn == null ? null : sliced(drawn);
        if (nine == null) {
            return LEAST_TEXT_INSET;
        }
        int border = Math.max(Math.max(nine.border().left(), nine.border().right()),
                Math.max(nine.border().top(), nine.border().bottom()));
        return Math.max(LEAST_TEXT_INSET, border / 2 + 2);
    }

    /** What writing was inset by before any of this, and the floor it keeps. */
    private static final int LEAST_TEXT_INSET = 4;

    /**
     * The smallest this element may be drawn and still be the picture somebody painted, or zero
     * where nothing about it is sliced.
     * <p>For a screen laying a box out around its own contents. A box sized to its text and nothing
     * else can come out smaller than the frame around it, and what is drawn then is the whole sprite
     * squashed into it - which is the "stretched and squished textures" the owner reported of the
     * pop-up notice. A layout that asks this can make room instead of finding out afterwards.
     * <p>Read off the sprite rather than written down, for the reason the check below is: the looks
     * do not agree on how thick a border is, and four of them paint one twice as thick as the rest.
     *
     * @return the least width and height, as x and y of a point; zero where there is nothing to fit
     */
    public static dev.gathering.core.ui.Rect smallestFor(Element element) {
        TextureAtlasSprite drawn = drawn(of(element));
        GuiSpriteScaling.NineSlice nine = drawn == null ? null : sliced(drawn);
        if (nine == null) {
            return dev.gathering.core.ui.Rect.NONE;
        }
        return new dev.gathering.core.ui.Rect(0, 0,
                Math.min(dev.gathering.core.ui.SpriteFrames.smallestFor(
                        nine.border().left(), nine.border().right()), nine.width()),
                Math.min(dev.gathering.core.ui.SpriteFrames.smallestFor(
                        nine.border().top(), nine.border().bottom()), nine.height()));
    }

    /**
     * Whether a box this size has room for its border to be itself.
     * <p>A nine-slice keeps its border at a fixed size and tiles what is between them. Give
     * it a box no wider than its two edges and there is nothing between them: the game tiles
     * what it can and runs the corners together, and what comes out is not the picture
     * anybody painted. Reported from a real session - "GUI borders also scale with zoom, that
     * makes certain zones (like graveyard or exile) look really bad when zoomed out on
     * certain themes like future sight" - the zone slots on a board scrolled right out
     * being the first boxes small enough for it to show.
     * <p>The border is read off the sprite that is about to be drawn rather than written down
     * anywhere: it is a number in a resource pack, and the fourteen shipped looks do not
     * agree on it - four draw a panel at sixteen pixels where the other ten draw it at eight.
     * A number in the mod would have been wrong for one of those groups.
     * <p>Stricter than the game's own rule, which only refuses a nine-slice with no middle
     * at all - except for art drawn no smaller than it was painted. See
     * {@link dev.gathering.core.ui.SpriteFrames#maySlice}.
     */
    private static boolean hasRoomForItsBorder(TextureAtlasSprite drawn, int width, int height) {
        GuiSpriteScaling.NineSlice nine = sliced(drawn);
        // Null where it is stretched or tiled, or before the atlas is stitched: nothing to
        // run out of room for, so it is drawn the way it always was.
        return nine == null
                || (dev.gathering.core.ui.SpriteFrames.maySlice(width, nine.border().left(), nine.border().right(), nine.width())
                        && dev.gathering.core.ui.SpriteFrames.maySlice(height, nine.border().top(), nine.border().bottom(), nine.height()));
    }

    /**
     * The nine-slice this sprite is drawn as, or null where it is stretched or tiled.
     * <p>Null rather than an exception all the way down: this is asked once per drawn
     * rectangle, and a frame that will not draw at all is worse than a frame drawn with one
     * panel sliced the wrong way.
     */
    private static GuiSpriteScaling.NineSlice sliced(TextureAtlasSprite drawn) {
        return drawn != null && scalingOf(drawn) instanceof GuiSpriteScaling.NineSlice nine ? nine : null;
    }

    /** How whoever painted this sprite said it stretches, which is "whole" when they did not say. */
    static GuiSpriteScaling scalingOf(TextureAtlasSprite drawn) {
        return drawn.contents().getAdditionalMetadata(GuiMetadataSection.TYPE).orElse(GuiMetadataSection.DEFAULT).scaling();
    }

    /** The stitched sprite behind a name, or null before the atlas has one. */
    private static TextureAtlasSprite drawn(Identifier sprite) {
        Minecraft client = Minecraft.getInstance();
        return client == null ? null : atlas(client).getSprite(sprite);
    }

    static TextureAtlas atlas(Minecraft client) {
        return client.getAtlasManager().getAtlasOrThrow(AtlasIds.GUI);
    }

    /**
     * Whether every pixel this element is painted with is solid, in the look in force: whether nothing behind a
     * box of it can show through.
     * <p>Asked of the flat board's felt, which is laid edge to edge over the window, before the world behind it
     * is left undrawn: every shipped look paints a solid felt, and a resource pack that paints a see-through one
     * keeps the world behind it. Read from the picture the sprite was stitched from, once for each sprite - a
     * reload or a change of look stitches a new one - and no, rather than a guess, when it cannot be read.
     */
    public static boolean isOpaque(Element element) {
        TextureAtlasSprite drawn = drawn(of(element));
        if (drawn == null) {
            return false;
        }
        if (drawn != opaqueAskedOf) {
            opaqueAnswer = everyPixelSolid(drawn);
            opaqueAskedOf = drawn;
        }
        return opaqueAnswer;
    }

    /** The sprite {@link #isOpaque} last read, and what it found: one, because only the felt asks. */
    private static TextureAtlasSprite opaqueAskedOf;
    private static boolean opaqueAnswer;

    private static boolean everyPixelSolid(TextureAtlasSprite drawn) {
        Minecraft client = Minecraft.getInstance();
        Identifier name = drawn.contents().name();
        if (client == null || name.equals(MissingTextureAtlasSprite.getLocation())) {
            // The game's own picture for a missing one, which is solid - but nothing anybody painted.
            return false;
        }
        // Where the stitched sprite came from: the atlas keeps only what it uploaded, so the file is read again.
        Identifier file = name.withPath(path -> "textures/gui/sprites/" + path + ".png");
        try (java.io.InputStream in = client.getResourceManager().open(file);
                com.mojang.blaze3d.platform.NativeImage picture = com.mojang.blaze3d.platform.NativeImage.read(in)) {
            for (int y = 0; y < picture.getHeight(); y++) {
                for (int x = 0; x < picture.getWidth(); x++) {
                    if (picture.getPixel(x, y) >>> 24 != 0xFF) {
                        return false;
                    }
                }
            }
            return picture.getWidth() > 0 && picture.getHeight() > 0;
        } catch (java.io.IOException | RuntimeException unreadable) {
            // A picture that cannot be read, or not in a form this can: drawn over a world, as it always was.
            return false;
        }
    }

    /**
     * How big a spinner is drawn, and how long one turn takes.
     * <p>Forty-four is the size the ring was drawn at. Halving a ring of dashes turns every
     * dash into a smudge, so it is blitted whole and simply left off a card with no room for
     * it - which the caller already checks, because the words underneath need room too.
     */
    public static final int SPINNER = 44;
    private static final long SPINNER_TURN_MILLIS = 640L;

    /**
     * The frames in order, held once.
     * <p>Rather than {@code Element.values()[...]} at the draw: an enum's {@code values()}
     * clones its array every call, and this one is called on every frame of a screen that may
     * have twenty cards on it still fetching.
     */
    private static final Element[] SPINNER_FRAMES = {
        Element.SPINNER_0, Element.SPINNER_1, Element.SPINNER_2, Element.SPINNER_3,
        Element.SPINNER_4,
    };

    /**
     * The frame of the spinner that belongs to right now, in the middle of the given box.
     * <p>Off the wall clock rather than off a tick count, because this is drawn on screens
     * that are open while the game is paused - and a spinner that stops whenever the world
     * does says the fetch has stopped too.
     */
    public static void spinner(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        int frame = (int) (net.minecraft.util.Util.getMillis() % SPINNER_TURN_MILLIS
                * SPINNER_FRAMES.length / SPINNER_TURN_MILLIS);
        draw(graphics, SPINNER_FRAMES[frame],
                x + (width - SPINNER) / 2, y + (height - SPINNER) / 2, SPINNER, SPINNER);
    }

    /**
     * How big an arrow is drawn: nine across the point, twelve along the base.
     * <p>Not square, because the sprite is not. It is cut off BDragon1727's sheet at nine by
     * twelve, and up and down are that turned a quarter - so which way round these two go
     * depends on which arrow it is. Drawing every one of them nine by nine squashed the two
     * that are taller than they are wide.
     */
    public static final int ARROW_ACROSS = 9;
    public static final int ARROW_ALONG = 12;

    /** How big a pip box's pieces are: two caps, and one cell per game of the match. */
    public static final int PIP_HIGH = 10;
    private static final int PIP_LEFT_WIDE = 3;
    private static final int PIP_CELL_WIDE = 5;
    private static final int PIP_RIGHT_WIDE = 2;

    /** How wide a box of this many pips comes out, so a caller can middle it. */
    public static int pipsWide(int total) {
        return PIP_LEFT_WIDE + PIP_CELL_WIDE * Math.max(0, total) + PIP_RIGHT_WIDE;
    }

    /**
     * A row of pips, the first {@code filled} of them lit.
     * <p>Built out of four sprites rather than drawn from one, so a match of any length gets
     * a box that really is that many cells wide.
     */
    public static void pips(GuiGraphicsExtractor graphics, int x, int y, int filled, int total) {
        draw(graphics, Element.PIP_LEFT, x, y, PIP_LEFT_WIDE, PIP_HIGH);
        int at = x + PIP_LEFT_WIDE;
        for (int index = 0; index < total; index++) {
            draw(graphics, index < filled ? Element.PIP_FULL : Element.PIP_EMPTY,
                    at, y, PIP_CELL_WIDE, PIP_HIGH);
            at += PIP_CELL_WIDE;
        }
        draw(graphics, Element.PIP_RIGHT, at, y, PIP_RIGHT_WIDE, PIP_HIGH);
    }

    /** One of the four arrows, at its own size, in the middle of the given box. */
    public static void arrow(GuiGraphicsExtractor graphics, Element which, int x, int y, int width, int height) {
        arrow(graphics, which, x, y, width, height, 0xFFFFFFFF);
    }

    /** The same, tinted: an arrow on a button that will not do anything is a dimmer one. */
    static void arrow(GuiGraphicsExtractor graphics, Element which, int x, int y, int width, int height, int color) {
        boolean upright = which == Element.ARROW_LEFT || which == Element.ARROW_RIGHT;
        int wide = upright ? ARROW_ACROSS : ARROW_ALONG;
        int tall = upright ? ARROW_ALONG : ARROW_ACROSS;
        draw(graphics, which, x + (width - wide) / 2, y + (height - tall) / 2, wide, tall, color);
    }

    public static void panel(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        draw(graphics, Element.PANEL, x, y, width, height);
    }

    public static void inset(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        draw(graphics, Element.PANEL_INSET, x, y, width, height);
    }

    public static void highlight(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        draw(graphics, Element.ROW_HIGHLIGHT, x, y, width, height);
    }

    public static void deckPanel(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        draw(graphics, Element.DECK_PANEL, x, y, width, height);
    }

    public static void scrollTrack(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        draw(graphics, Element.SCROLL_TRACK, x, y, width, height);
    }

    public static void scrollThumb(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        draw(graphics, Element.SCROLL_THUMB, x, y, width, height);
    }
}
