package dev.gathering.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.gathering.client.GatheringSprites.Element;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

/**
 * Buttons that behave like buttons.
 * <p>Everything clickable in this mod used to be a rectangle that happened to react to a
 * click. That is not the same thing: a real button lights up when the cursor is over it, dips
 * when you press it, clicks when it takes, grays out when it will not, and can be reached with
 * the keyboard. Losing any of those makes a screen feel broken even when it works, because you
 * cannot tell whether anything happened.
 * <p>So these are vanilla {@link Button}s: vanilla's states, vanilla's focus, vanilla's click.
 * Only the face is the mod's own, and only because the mod now has looks - a gray vanilla
 * button sitting inside a brown Retro panel is exactly the "nearly like the others" problem
 * this used to avoid by not skinning them at all. Everything a player already knows about
 * these still holds; they are only painted in the look they are sitting in.
 * <p>The one thing vanilla has no notion of is a button that is <em>currently chosen</em>,
 * which a format picker needs, so {@link #toggle} adds that on top and nothing else.
 * <p>Client-only.
 */
public final class GatheringButtons {

    /** The label on a button that will do something, and on one that will not. */
    private static final int LABEL = 0xE8E4DC;
    private static final int LABEL_OFF = 0x8A8681;

    /**
     * How far in from a button's edge its label stops.
     * <p>Vanilla's own is two, which is nothing: it was drawn for a button whose face is a flat
     * gradient with no border to speak of. Several of this mod's looks are built around a frame
     * somebody drew - Ember, Arcane, Verdant, Royal - and those frames reach several pixels in on
     * every side, so a label allowed within two pixels of the edge sat on the frame or ran under it.
     * The owner reported it on Ember.
     * <p>Six, which is what the screens that size a button to its label already leave: a button wide
     * enough for its words is now a button whose words fit inside its border, rather than one whose
     * words fit inside its rectangle.
     */
    private static final int LABEL_MARGIN = 6;

    private GatheringButtons() {
    }

    public static Button of(int x, int y, int width, int height, Component label, Runnable action) {
        return new Fitting(x, y, width, height, label, ignored -> action.run());
    }

    /** The same, at a rectangle worked out in the pure layout module. */
    public static Button of(dev.gathering.core.ui.Rect at, Component label, Runnable action) {
        return of(at.x(), at.y(), at.width(), at.height(), label, action);
    }

    /**
     * A button whose label fits inside it.
     * <p>Vanilla scrolls a label too wide for its button, back and forth, forever. On a button
     * you press once that is not reading - it is a word arriving in installments, and the
     * moment you look at it you are as likely to see "ack to printe" as anything. A screenshot
     * of this mod's own pen showed exactly that.
     * <p>So it shrinks to fit and then trims, which is what every other piece of text here
     * does. The one thing it must never do is show a fragment that reads as a different word.
     */
    private static class Fitting extends Button {

        /** Whether the mouse is currently held down on this button. */
        private boolean held;

        /**
         * Whether this button stays pressed in of its own accord.
         * <p>An option that is currently on is a button that is currently down - which is
         * what a pressed face already means, and what every physical control with two states
         * has always looked like. Asked here rather than drawn on top, so a latched button
         * and a held one are the same picture and there is one place that decides it.
         */
        boolean stuckDown() {
            return false;
        }

        private Fitting(int x, int y, int width, int height, Component label, OnPress onPress) {
            super(x, y, width, height, label, onPress, DEFAULT_NARRATION);
        }

        /**
         * What is said about this button's state after its name, as a key with the name in it, or null for
         * a button that has no state.
         * <p>A ring and a pressed-in face are both only pictures. Read out, a format picker was a row of
         * eight formats with nothing to say which one the table was set to, and the color filters were six
         * colors that sounded the same on and off.
         */
        String stateKey() {
            return null;
        }

        @Override
        protected MutableComponent createNarrationMessage() {
            MutableComponent says = super.createNarrationMessage();
            String state = stateKey();
            return state == null ? says : Component.translatable(state, says);
        }

        /**
         * Remembers that the button is being held, so the face can dip.
         * <p>Through {@code mouseClicked} and {@code mouseReleased} rather than through
         * {@code onClick}, which NeoForge has deprecated in favor of a three-argument form
         * it patched in. These two are vanilla, are not deprecated, and are the same on both
         * loaders - and {@code common} may not name a Forge addition at all.
         */
        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            held = super.mouseClicked(mouseX, mouseY, button);
            return held;
        }

        @Override
        public boolean mouseReleased(double mouseX, double mouseY, int button) {
            held = false;
            return super.mouseReleased(mouseX, mouseY, button);
        }

        /**
         * The face, in whatever look is on, and then the label.
         * <p>The same three states vanilla draws and in the same order, so that a button
         * behaves identically and only looks different. The alpha is honored because screens
         * fade widgets in and out and a face that ignored it would pop.
         */
        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            // Held only counts while the cursor is still on it: dragging off a button you
            // are holding is how everybody cancels a press they did not mean, and a face that
            // stayed dipped would say the press is still going to happen.
            boolean down = stuckDown() || (held && isHovered());
            Element face = !active
                    ? Element.BUTTON_OFF
                    : down ? Element.BUTTON_DOWN
                    : isHoveredOrFocused() ? Element.BUTTON_HOVER : Element.BUTTON;
            RenderSystem.enableBlend();
            graphics.setColor(1.0F, 1.0F, 1.0F, alpha);
            GatheringSprites.draw(graphics, face, getX(), getY(), getWidth(), getHeight());
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            // And the label goes down with it. A face that dips under words that do not is a
            // button with a sticker on it; the one pixel is most of why a press feels like one.
            graphics.pose().pushPose();
            graphics.pose().translate(0.0F, down ? 1.0F : 0.0F, 0.0F);
            renderString(graphics, Minecraft.getInstance().font,
                    (active ? LABEL : LABEL_OFF) | Mth.ceil(alpha * 255.0F) << 24);
            graphics.pose().popPose();
        }

        /** The size every button in its row agreed on, or zero to fit this label alone. */
        float rowScale;

        @Override
        public void renderString(GuiGraphics graphics, Font font, int color) {
            int centerX = getX() + getWidth() / 2;
            int y = getY() + (getHeight() - font.lineHeight) / 2 + 1;
            int room = getWidth() - LABEL_MARGIN * 2;
            if (keepsRowScale(font)) {
                GuiText.drawCenteredAt(graphics, font, getMessage(), centerX, y, rowScale, color);
                return;
            }
            GuiText.drawCentered(graphics, font, getMessage(), centerX, y, room, color);
        }

        /** Whether the row's size is used - it is, unless even that would not fit this label. */
        private boolean keepsRowScale(Font font) {
            return rowScale > 0f && font.width(getMessage()) * rowScale <= getWidth() - LABEL_MARGIN * 2;
        }

        /** The size this label would be drawn at on its own. */
        float aloneScale(Font font) {
            return GuiText.fittedScale(font, getMessage(), getWidth() - LABEL_MARGIN * 2);
        }

        /** The size this label is drawn at. */
        float labelScale(Font font) {
            return keepsRowScale(font) ? rowScale : aloneScale(font);
        }
    }

    /**
     * The size a worded button draws its label at, or zero for a button whose face is a symbol.
     * <p>For the scripted accessibility check, which has to see what is drawn rather than what
     * a row asked for.
     */
    static float labelScale(Button button) {
        return button instanceof Fitting fitting && worded(button)
                ? fitting.labelScale(Minecraft.getInstance().font) : 0f;
    }

    private static boolean worded(Button button) {
        return button instanceof Fitting && !(button instanceof Marked) && !(button instanceof Pointing);
    }

    /**
     * Makes a row of buttons draw their labels at one size.
     * <p>Each label fitted on its own gives a row in as many sizes as it has lengths: an audit
     * photographed "Overview" at full size beside a squeezed "Standings" in the same row of
     * tabs, at enlarged text in a small window. The row takes the smallest size any of its
     * labels needs, so a label is never drawn larger than its neighbors only because it is
     * shorter. Buttons that are not this kind - an arrow, a glyph - keep their own faces.
     * <p>Measured once, when the row is built; a screen rebuilds its buttons when the text
     * size changes.
     */
    public static void matchLabels(java.util.Collection<? extends Button> row) {
        Font font = Minecraft.getInstance().font;
        float least = Float.MAX_VALUE;
        for (Button button : row) {
            if (worded(button) && button instanceof Fitting fitting) {
                least = Math.min(least, fitting.aloneScale(font));
            }
        }
        if (least == Float.MAX_VALUE) {
            return;
        }
        for (Button button : row) {
            if (worded(button) && button instanceof Fitting fitting) {
                fitting.rowScale = least;
            }
        }
    }

    /**
     * A button whose label is a direction rather than a word.
     * <p>Page turns were the characters "&lt;" and "&gt;" set in the game's font. That is a
     * button labeled with punctuation: at a glance it reads as text somebody forgot to
     * finish rather than as a control, and it says nothing to a screen reader either. This
     * draws the arrow and keeps a real sentence as the message, so the narration and the
     * tooltip both say what pressing it does while the face says which way it goes.
     *
     * @param says what this arrow does, for the tooltip and the narrator - never drawn
     */
    public static Button arrow(
            int x, int y, int width, int height, Element which, Component says, Runnable action) {
        return arrow(x, y, width, height, () -> which, says, action);
    }

    /**
     * The same, for a button whose arrow turns round - a sort order, say.
     * <p>Asks a supplier rather than holding the direction, for the reason {@link #toggle}
     * does: a button that remembers its own answer is a button that can disagree with the
     * screen about which way the list is currently sorted.
     */
    public static Button arrow(int x, int y, int width, int height, Supplier<Element> which,
            Component says, Runnable action) {
        Pointing button = new Pointing(x, y, width, height, says, ignored -> action.run(), which);
        button.setTooltip(Tooltip.create(says));
        return button;
    }

    /**
     * A button whose face is one character but whose message is a sentence.
     * <p>The same problem the arrows solve, for the one control where the mark really is the
     * label: a help button is a question mark everywhere, and drawing an arrow on it would be
     * worse. What it must not do is <em>be</em> a question mark to everything that reads the
     * button - the tooltip, the narrator, and the test that looks for exactly this.
     *
     * @param mark what is drawn on it, one or two characters
     * @param says what pressing it does, for the tooltip and the narrator
     */
    public static Button glyph(
            int x, int y, int width, int height, String mark, Component says, Runnable action) {
        return glyph(x, y, width, height, Component.literal(mark), says, action);
    }

    /**
     * The same, for a face that is a symbol rather than a character of ordinary text.
     * <p>A mana pip is a glyph in the mod's own font, and a font is carried on the component
     * rather than on the string - so a face taken as text would arrive here as the private-use
     * codepoint set in the game's font, which is a blank box. This is the whole reason the
     * face is a component and the message is a different one: the pip is a picture, and a
     * picture is not something the narrator can read out.
     *
     * @param mark what is drawn on it, styled however it needs to be
     * @param says what pressing it does, for the tooltip and the narrator
     */
    public static Button glyph(
            int x, int y, int width, int height, Component mark, Component says, Runnable action) {
        Marked button = new Marked(x, y, width, height, says, ignored -> action.run(), mark);
        button.setTooltip(Tooltip.create(says));
        return button;
    }

    /**
     * A symbol-faced button that stays pressed in while its option is on.
     * <p>For a filter: the mana orbs on a collection are six controls that are each either
     * doing something or not, and the way to say that is the way every button says it, by
     * being down. What was there before was a gold line drawn under the button - a second
     * vocabulary invented for one row, which had to be learned and which nothing else in the
     * mod used.
     * <p>Asks a supplier rather than holding a flag, for the reason {@link #toggle} does: a
     * button that remembers its own answer is a button that can disagree with the screen
     * about what is currently filtered.
     *
     * @param mark what is drawn on it, styled however it needs to be
     * @param says what pressing it does, for the tooltip and the narrator
     * @param on   whether the option this button stands for is currently on
     */
    public static Button latch(int x, int y, int width, int height, Component mark,
            Component says, BooleanSupplier on, Runnable action) {
        Latched button = new Latched(x, y, width, height, says, ignored -> action.run(), mark, on);
        button.setTooltip(Tooltip.create(says));
        return button;
    }

    /** The same, at a rectangle worked out in the pure layout module. */
    public static Button latch(dev.gathering.core.ui.Rect at, Component mark, Component says,
            BooleanSupplier on, Runnable action) {
        return latch(at.x(), at.y(), at.width(), at.height(), mark, says, on, action);
    }

    private static final class Latched extends Marked {

        private final BooleanSupplier on;

        private Latched(int x, int y, int width, int height, Component says, OnPress onPress,
                Component mark, BooleanSupplier on) {
            super(x, y, width, height, says, onPress, mark);
            this.on = on;
        }

        @Override
        boolean stuckDown() {
            return on.getAsBoolean();
        }

        @Override
        String stateKey() {
            return on.getAsBoolean() ? "narration.gathering.on" : "narration.gathering.off";
        }
    }

    private static class Marked extends Fitting {

        private final Component mark;

        Marked(int x, int y, int width, int height, Component says, OnPress onPress,
                Component mark) {
            super(x, y, width, height, says, onPress);
            this.mark = mark;
        }

        @Override
        public void renderString(GuiGraphics graphics, Font font, int color) {
            GuiText.drawCentered(graphics, font, mark,
                    getX() + getWidth() / 2,
                    getY() + (getHeight() - font.lineHeight) / 2 + 1,
                    getWidth() - LABEL_MARGIN * 2, color);
        }
    }

    private static final class Pointing extends Fitting {

        private final Supplier<Element> which;

        private Pointing(int x, int y, int width, int height, Component says, OnPress onPress,
                Supplier<Element> which) {
            super(x, y, width, height, says, onPress);
            this.which = which;
        }

        /**
         * Keeps the tooltip saying whatever the message says.
         * <p>A sort order's arrow turns round and its sentence turns with it; a tooltip set
         * once when the button was made would go on describing the other direction forever.
         */
        @Override
        public void setMessage(Component says) {
            super.setMessage(says);
            setTooltip(Tooltip.create(says));
        }

        /**
         * The arrow instead of the words, dimmed when the button will not do anything.
         * <p>Dimming matters more here than on a worded button: a label grays out on its own
         * because the text is drawn in a second color, and an arrow blitted at full strength
         * onto a dead button is the one part of it still claiming to work.
         */
        @Override
        public void renderString(GuiGraphics graphics, Font font, int color) {
            float shade = active ? 1.0F : 0.55F;
            graphics.setColor(shade, shade, shade, alpha);
            GatheringSprites.arrow(graphics, which.get(), getX(), getY(), getWidth(), getHeight());
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    /**
     * A button that shows whether its option is the one currently picked.
     * <p>Asks a supplier rather than holding a flag, so one button cannot disagree with the
     * screen about what is selected - which is exactly what happens when eight buttons each
     * remember their own answer.
     */
    public static Button toggle(
            int x, int y, int width, int height, Component label, BooleanSupplier chosen, Runnable action) {
        return new Toggle(x, y, width, height, label, ignored -> action.run(), chosen);
    }

    /** Named rather than anonymous only because a subclass may reach {@code DEFAULT_NARRATION}. */
    private static final class Toggle extends Fitting {

        private final BooleanSupplier chosen;

        private Toggle(
                int x, int y, int width, int height, Component label, OnPress onPress, BooleanSupplier chosen) {
            super(x, y, width, height, label, onPress);
            this.chosen = chosen;
        }

        @Override
        String stateKey() {
            return chosen.getAsBoolean() ? "narration.gathering.chosen" : "narration.gathering.not_chosen";
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            super.renderWidget(graphics, mouseX, mouseY, partialTick);
            if (chosen.getAsBoolean()) {
                // Thicker than a hover ring: a single-pixel outline on a vanilla button's
                // own border is nearly invisible, and this has to be findable at a glance.
                GatheringSprites.draw(graphics, Element.CHOSEN_RING,
                        getX(), getY(), getWidth(), getHeight());
            }
        }
    }

    /**
     * The click a button makes, for the things that cannot be buttons.
     * <p>A card on the table and a row in a list are not widgets and should not become them -
     * a hundred-row deck list made of a hundred focusable buttons is a screen you cannot tab
     * through. They still have to sound like they were pressed, because that noise is how a
     * player knows the click landed on something.
     */
    public static void clickSound() {
        Minecraft.getInstance().getSoundManager()
                .play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
    }
}
