package dev.gathering.core.ui;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A long list read a page at a time, and what has arrived of it so far.
 * <p>The far end holds the list and answers with pages; a screen that scrolls wants the rows between two places,
 * which are usually in two pages at once and usually already here. So this keeps the pages that have come,
 * hands back a row by its place in the whole list, and says which page is worth asking for next: one in view
 * first, then the one below it, so a player scrolling at an ordinary pace never sees a gap.
 * <p><b>One question in flight at a time.</b> The server answers one search a tick for each player and keeps
 * only the newest of any that arrive faster, so two asked together would lose the first.
 * <p>Every question has a number, and an answer is only believed as far as its number allows. An answer to the
 * search before this one is dropped. An answer to this search from before a card was taken is drawn, because it
 * is nearer the truth than a gap, and asked for again. The same question answered a second time is the far end
 * saying it has learned something since, so what was read before it is asked for again too.
 * <p>Pure. Times are whatever the caller counts in; a screen counts ticks.
 */
public final class PagedRows<T> {

    /** How long an answer is waited for before the same page is asked for again. */
    public static final int GIVES_UP_AFTER = 60;

    /** One question to send: which page, and the number its answer has to carry. */
    public record Ask(int page, int revision) {
    }

    private record Page<T>(int revision, List<T> rows) {
    }

    private final int perPage;
    private final Map<Integer, Page<T>> pages = new HashMap<>();

    /** The number the last question went out under. Never zero, which an answer nobody asked for carries. */
    private int revision;
    /** The first number that belongs to the search being shown, and the first since anything last changed. */
    private int searchFrom = 1;
    private int changedFrom = 1;
    /** Whether what is held is from the search before, kept up until this one has an answer. */
    private boolean leftOver = true;
    private boolean answered;

    private Ask waitingFor;
    private long waitingSince;
    private int count;

    public PagedRows(int perPage) {
        this.perPage = Math.max(1, perPage);
    }

    public int perPage() {
        return perPage;
    }

    /** How many rows the whole list has, as the newest answer counted them. */
    public int count() {
        return count;
    }

    /** Whether anything has been heard at all. An empty list and one nobody has read are drawn differently. */
    public boolean answered() {
        return answered;
    }

    /** The row at this place in the whole list, where its page has come. */
    public Optional<T> at(int index) {
        if (index < 0 || index >= count) {
            return Optional.empty();
        }
        Page<T> page = pages.get(index / perPage);
        int within = index % perPage;
        return page == null || within >= page.rows().size() ? Optional.empty() : Optional.of(page.rows().get(within));
    }

    /** A different search. What is showing stays until the first answer to it arrives. */
    public void restart() {
        searchFrom = revision + 1;
        changedFrom = searchFrom;
        leftOver = true;
        waitingFor = null;
    }

    /** The same search over a list that has just changed, so every page of it is to be read again. */
    public void changed() {
        changedFrom = revision + 1;
        waitingFor = null;
    }

    /** The page this row is on is worth reading again, though nothing says it changed. */
    public void lookAgain(int index) {
        pages.computeIfPresent(index / perPage, (at, page) -> new Page<>(0, page.rows()));
    }

    /**
     * The next page to ask for, if there is one and nothing is still being waited for.
     *
     * @param first the first place showing
     * @param last  the last place showing, or below {@code first} where nothing is known yet
     */
    public Optional<Ask> next(int first, int last, long now) {
        if (waitingFor != null && now - waitingSince < GIVES_UP_AFTER) {
            return Optional.empty();
        }
        int wanted = pageWanted(first, last);
        if (wanted < 0) {
            return Optional.empty();
        }
        waitingFor = new Ask(wanted, ++revision);
        waitingSince = now;
        return Optional.of(waitingFor);
    }

    private int pageWanted(int first, int last) {
        // A search nobody has answered yet starts at its top, wherever the one before it was being read.
        if (leftOver) {
            return 0;
        }
        if (count == 0) {
            return stale(0) ? 0 : -1;
        }
        int lastPage = (count - 1) / perPage;
        int from = Math.clamp(first / perPage, 0, lastPage);
        int to = Math.clamp(Math.max(first, last) / perPage, from, lastPage);
        for (int page = from; page <= Math.min(to + 1, lastPage); page++) {
            if (stale(page)) {
                return page;
            }
        }
        return -1;
    }

    private boolean stale(int page) {
        Page<T> held = pages.get(page);
        return held == null || held.revision() < changedFrom;
    }

    /**
     * A page has come.
     *
     * @return whether it is the first answer to a new search, which is when a screen goes back to the top
     */
    public boolean answered(int answers, int page, int total, List<T> rows) {
        if (answers < searchFrom || answers > revision) {
            return false;
        }
        if (waitingFor != null && waitingFor.revision() == answers) {
            waitingFor = null;
        }
        boolean first = leftOver;
        if (leftOver) {
            pages.clear();
            leftOver = false;
        } else if (total != count) {
            // Somebody else took a card, or put one in. Every page read before this one is a page of a
            // different list.
            changedFrom = Math.max(changedFrom, answers);
        }
        answered = true;
        count = Math.max(0, total);
        Page<T> held = pages.get(page);
        if (held != null && held.revision() == answers) {
            // Nobody asked twice, so the far end had more to say: it has put names to cards it could not name
            // before, and a list sorted by name is in another order without being a card longer.
            changedFrom = Math.max(changedFrom, answers);
        }
        if (held == null || held.revision() <= answers) {
            pages.put(page, new Page<>(answers, List.copyOf(rows)));
        }
        pages.keySet().removeIf(at -> at * perPage >= Math.max(1, count));
        return first;
    }
}
