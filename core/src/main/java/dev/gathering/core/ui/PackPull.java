package dev.gathering.core.ui;

/**
 * A hand to tear the wrapper with, for somebody who has none on a mouse.
 * <p>The wrapper comes apart where it is pulled and only where it is pulled, which left a player on the
 * keyboard looking at a pack they could close but not open. This takes hold of the middle of the crimp and
 * drags it up and away at the pace a hand does, through the same {@link PackCloth} a real one pulls - so it
 * is the same tear, and the wrapper has no second way of being open that nothing ever tore.
 * <p>Pure, like the sheet it pulls: how long has passed is handed in.
 */
public final class PackPull {

    /** Where the crimp is taken hold of, across the wrapper and down it. */
    private static final float FROM_ACROSS = 0.5f;
    private static final float FROM_DOWN = 0.05f;

    /** How far across and up the hand travels each second, in wrapper widths and heights. */
    private static final float ACROSS_A_SECOND = 0.62f;
    private static final float UP_A_SECOND = 0.3f;

    /** The most one frame may move the hand, so a stalled window does not fling the wrapper away. */
    private static final float MOST_SECONDS = 0.1f;

    private boolean pulling;
    private float seconds;

    /**
     * Takes hold of the crimp and starts pulling.
     *
     * @param tallness the pack's height over its width, as {@link PackCloth#grab(float, float, float)} asks
     * @return whether there was anything to take hold of
     */
    public boolean begin(PackCloth cloth, float tallness) {
        seconds = 0f;
        pulling = !cloth.isOpen() && cloth.grab(FROM_ACROSS, FROM_DOWN, tallness);
        return pulling;
    }

    /** Moves the hand on by this long, and lets go once the pack is open. Does nothing when not pulling. */
    public void advance(PackCloth cloth, float since) {
        if (!pulling) {
            return;
        }
        if (!cloth.isHeld()) {
            // Somebody clicked beside the pack, which lets go of it. It can be taken hold of again.
            pulling = false;
            return;
        }
        if (cloth.isOpen()) {
            cloth.letGo();
            pulling = false;
            return;
        }
        seconds += Math.max(0f, Math.min(MOST_SECONDS, since));
        cloth.dragTo(FROM_ACROSS + ACROSS_A_SECOND * seconds, FROM_DOWN - UP_A_SECOND * seconds);
    }

    /** Leaves the wrapper to somebody else, which is a hand on the mouse taking hold of it. */
    public void stop() {
        pulling = false;
    }

    public boolean isPulling() {
        return pulling;
    }
}
