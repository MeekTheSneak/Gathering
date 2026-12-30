package dev.gathering.core.ui;

/**
 * Whole notches out of a wheel that does not always turn in them.
 * <p>A mouse sends one notch at a time, but a trackpad sends dozens of small pieces of one for a single
 * swipe, and so does a mouse with the scroll sensitivity turned down. A list that moves a row for every
 * event runs away under two fingers, and a screen that turns a page for every event is worse: a gentle
 * swipe went from the first page of the standings to the last.
 * <p>So the pieces are added up and only a whole notch moves anything, which is what the game itself does
 * with the hotbar. Turning back the other way forgets what was owed: somebody who changes their mind
 * should not have to undo the half notch they never saw.
 * <p>A grid that moves by the pixel hands it pixels instead of notches and gets whole pixels back, with the
 * part of one that was left over kept for the next piece rather than rounded away.
 * <p>One of these per thing that scrolls, kept by the screen.
 */
public final class WheelNotches {

    private double owed;

    /**
     * The whole notches this turn finished, positive towards the top, or zero while it is still short of one.
     *
     * @param wheel the wheel's movement, as the game reports it
     */
    public int turned(double wheel) {
        if (Math.signum(wheel) != Math.signum(owed)) {
            owed = 0;
        }
        owed += wheel;
        int whole = (int) owed;
        owed -= whole;
        return whole;
    }
}
