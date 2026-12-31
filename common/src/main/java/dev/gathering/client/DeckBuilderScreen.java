package dev.gathering.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.gathering.client.GatheringSprites.Element;
import dev.gathering.core.collection.BuildCard;
import dev.gathering.core.collection.CardKind;
import dev.gathering.core.collection.DeckBuild;
import dev.gathering.core.ui.CardShape;
import dev.gathering.core.ui.ListScroll;
import dev.gathering.core.ui.Rect;
import dev.gathering.core.ui.WheelNotches;
import dev.gathering.item.CardComponent;
import dev.gathering.item.CardItem;
import dev.gathering.network.BuildDeckPayload;
import dev.gathering.network.CardSummary;
import dev.gathering.network.CollectionPagePayload;
import dev.gathering.network.CollectionQuery;
import dev.gathering.network.CollectionSearchPayload;
import dev.gathering.network.PocketCardsPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;

/**
 * Building a deck out of a collection, a card at a time.
 * <p>The box down one side and the deck down the other, which is the shape every deck site
 * settled on because it is the shape of the job: you are looking at what you have and
 * deciding what goes in. Click a card to put it in, click a row of the list to take it back
 * out. Nothing is committed until Finish, so the whole session is a thing somebody can back
 * out of - the collection is not touched until the deck is made.
 * <p><b>All the arithmetic is somewhere else.</b> The piles, the counts, the curve and the
 * color-identity check are {@link DeckBuild}'s, which is pure and checked in milliseconds;
 * this class positions rectangles and sends two payloads. That split is the reason a screen
 * this size is worth having at all.
 * <p><b>It refuses nothing.</b> Not a fifth copy, not an off-color card, not a hundred and
 * one cards. Those are reported, which is what a builder is for, and the deck check at the
 * door is this mod's one referee.
 * <p>Client-only.
 */
public final class DeckBuilderScreen extends ChildScreen {

    private static final int MARGIN = 12;
    private static final int GAP = 6;
    private static final int TOP_BAR = 62;

    /**
     * How much room the head of the screen wants.
     * <p>The name box and the search box, or neither. Adding cards to a deck you are already
     * holding has nothing to type, and a head kept at its full height for two boxes that are
     * not there is fifty pixels of nothing above the cards.
     */
    private int topBar() {
        return fromPockets() ? MARGIN + 14 : TOP_BAR;
    }
    /**
     * The foot is as tall as what has to go in it.
     * <p>The hint used to be squeezed into the gap between the buttons at either end, which
     * is not a width anybody chose - it is whatever those buttons left - and on an ordinary
     * window it was not enough, so the line was cut off mid-word. A line that cannot be read
     * is not a hint. It gets its own row now, across the whole foot, over as many lines as it
     * needs, and the foot is built around that rather than the other way round.
     */
    private int bottomBar() {
        return footer().height() + GAP * 3 + hintLines() * (this.font.lineHeight + 1);
    }

    private dev.gathering.core.ui.BuilderFooter footer() {
        return dev.gathering.core.ui.BuilderFooter.of(this.width, this.height, !fromPockets());
    }

    private int hintLines() {
        return GuiText.linesNeeded(this.font, hint(), Math.max(1, this.width - MARGIN * 2));
    }

    private Component hint() {
        return Component.translatable(fromPockets()
                ? "screen.gathering.builder.pockets_hint"
                : "screen.gathering.builder.hint");
    }

    /** How much of the width the box gets. The rest is the deck, which is a list of text. */
    private static final float BOX_SHARE = 0.62f;

    private static final int CARD_WIDTH_WANTED = 62;
    private static final int CARD_WIDTH_LEAST = 34;

    /** How far outside a cell the commander's ring and the hover ring are drawn. */
    private static final int RING_REACH = 2;

    /**
     * How far a panel's own frame reaches in: its nine-slice border, which is eight.
     * <p>Not four. Four is what the neutral theme's wall happens to measure; Future Sight's
     * chrome band is the full eight and Retro's pressed border reads wider, so a box drawn
     * only four pixels outside its cards put the top row of them on the frame.
     */
    private static final int BOX_WALL = 8;
    private static final int ROW_HEIGHT = 11;

    private static final int TEXT = 0xFFDDE3EC;
    private static final int DIM = 0xFF8A94A3;
    private static final int ACCENT = 0xFFE8C86A;
    private static final int WARN = 0xFFE07A7A;
    private static final int COUNT_TEXT = 0xFFFFF0D0;

    private final BlockPos where;
    private final String label;


    /** What the deck being built will be sleeved in. Picked here, carried to the deck. */
    private dev.gathering.core.card.Sleeve sleeve = dev.gathering.core.card.Sleeve.DEFAULT;

    private DeckBuild build = DeckBuild.EMPTY;

    /**
     * The deck grouped for drawing, worked out when the deck changes rather than every frame.
     * <p>Grouping a hundred-card deck builds two maps, a list per kind, a row per copy, and then
     * sorts each pile - and it was being done on every frame, three times over with the
     * colors outside the commander's identity and the mana curve beside it. That is several hundred
     * allocations and a sort, sixty times a second, to draw a list that only moves when somebody
     * clicks. The sideboard screen made exactly this fix and wrote down why; the builder never got
     * it. {@code DeckBuild} is a record replaced whole on every edit, so identity is the whole test.
     */
    private DeckBuild groupedFrom;
    private java.util.Map<CardKind, List<DeckBuild.Row>> grouped = java.util.Map.of();
    private List<BuildCard> outsideIdentity = List.of();
    private int[] curve = new int[0];

    /**
     * One section of the list column: a heading, the rows under it, and which pile they are in.
     * <p>The piles of the deck and the sideboard at the foot of them, in one list, because they
     * scroll as one column and a click has to be able to say which pile the row it landed on
     * belongs to - the same card can be in both.
     */
    private record Section(Component heading, List<DeckBuild.Row> rows, DeckBuild.Pile pile) {
    }

    private List<Section> sections = List.of();

    private void regroupIfChanged() {
        if (build == groupedFrom) {
            return;
        }
        groupedFrom = build;
        grouped = build.byKind();
        outsideIdentity = build.outsideIdentity();
        curve = build.curve();

        List<Section> laidOut = new ArrayList<>();
        grouped.forEach((kind, rows) -> laidOut.add(new Section(
                Component.translatable("deck.gathering.kind.counted",
                        Component.translatable(kind.translationKey()),
                        rows.stream().mapToInt(DeckBuild.Row::count).sum()), rows,
                kind == CardKind.COMMANDER ? DeckBuild.Pile.COMMANDERS : DeckBuild.Pile.MAINBOARD)));
        List<DeckBuild.Row> aside = build.sideboardRows();
        if (!aside.isEmpty()) {
            laidOut.add(new Section(
                    Component.translatable("screen.gathering.deck.sideboard", build.sideboard().size()),
                    aside, DeckBuild.Pile.SIDEBOARD));
        }
        this.sections = List.copyOf(laidOut);
        this.deckScroll = listLayout().scrollWithin(deckScroll, rowCounts());
    }

    /** How many rows each section has, which is all the list layout needs to place them. */
    private List<Integer> rowCounts() {
        List<Integer> counts = new ArrayList<>(sections.size());
        for (Section section : sections) {
            counts.add(section.rows().size());
        }
        return counts;
    }
    private CollectionQuery query = CollectionQuery.EVERYTHING;
    private int page;
    private int pages = 1;
    private List<CollectionPagePayload.Row> rows = List.of();


    private EditBox searchBox;
    private EditBox nameBox;

    /** Set when the cards come out of the player's own pockets - see the second constructor. */
    private final InteractionHand hand;

    private int deckScroll;

    public DeckBuilderScreen(Screen back, BlockPos where, String label) {
        super(Component.translatable("screen.gathering.builder"), back, false);
        this.where = where;
        this.hand = null;
        this.label = label == null ? "" : label;
        this.kept = DeckBuildDrafts.at(where);
        this.build = kept.build();
        this.sleeve = kept.sleeve();
    }

    /**
     * The same screen, over the cards in your pockets instead of a box.
     * <p>Adding rather than building: the deck already exists and is in your hand, so there
     * is no name to type, no commander to name and no sleeve to pick - only which of the
     * cards you are carrying go in. Which is the whole of what took so long before, when the
     * only way to do it was to carry the deck and right-click each stack in turn.
     * <p>No search box and no paging beyond what the grid needs. A collection is thousands of
     * cards and has to be searched; an inventory is thirty-six slots and can simply be shown.
     */
    public DeckBuilderScreen(Screen back, InteractionHand hand) {
        super(Component.translatable("screen.gathering.builder.pockets"), back, false);
        this.where = null;
        this.hand = hand;
        this.label = "";
        this.kept = DeckBuildDrafts.Draft.BLANK;
    }

    /** Whether this is adding to a deck in hand rather than building one out of a box. */
    private boolean fromPockets() {
        return hand != null;
    }

    /**
     * How many more cards the deck in hand has room for, less what is already picked.
     * <p>Only asked in pockets mode, where the deck already exists and is already part full.
     * Without it the screen would happily take a hundred picks against a deck with sixty
     * cards in it and let the server refuse forty of them afterwards, which is a screen that
     * said yes to something that was never going to happen.
     */
    private int room() {
        if (!fromPockets()) {
            return dev.gathering.item.DeckComponent.MAX_CARDS;
        }
        return Math.max(0,
                dev.gathering.item.DeckComponent.MAX_CARDS - alreadyInTheDeck() - build.total());
    }

    /** How many cards the deck in hand is already holding. Nothing outside pockets mode. */
    private int alreadyInTheDeck() {
        if (!fromPockets()) {
            return 0;
        }
        var player = net.minecraft.client.Minecraft.getInstance().player;
        return player == null
                ? 0
                : dev.gathering.item.DeckItem.contentsOf(player, hand)
                        .map(dev.gathering.item.DeckComponent::totalCards)
                        .orElse(0);
    }

    @Override
    protected void init() {
        // A menu is placed where the right-click was, so a resized window - or a detour
        // through the sleeve picker and back - leaves it drawn over a screen it no longer
        // fits, with its rows nowhere near the words on them.
        this.menu = null;
        String searching = searchBox == null ? query.text() : searchBox.getValue();
        String named = nameBox == null ? kept.name() : nameBox.getValue();
        this.nameBox = null;
        this.searchBox = null;

        dev.gathering.core.ui.BuilderFooter footer = footer();
        if (!fromPockets()) {
            int boxWidth = boxPane().width();
            this.nameBox = new EditBox(this.font, MARGIN, MARGIN + 12, Math.min(180, boxWidth), 16,
                    Component.translatable("screen.gathering.builder.name"));
            this.nameBox.setHint(Component.translatable("screen.gathering.builder.name_hint"));
            // The room before the words, in both boxes: a box starts out holding thirty-two characters
            // and cuts what it is given to that, so coming back from the sleeves shortened a long name.
            this.nameBox.setMaxLength(BuildDeckPayload.LONGEST_NAME);
            this.nameBox.setValue(named);
            addRenderableWidget(this.nameBox);

            // Over the deck it empties, on the row the name is on. Closing the screen used to be how a deck
            // was started again; closing keeps it now, so starting again has a button of its own.
            Rect over = deckPane();
            int wide = Math.min(START_OVER, over.width());
            this.startOver = addRenderableWidget(GatheringButtons.of(over.right() - wide, MARGIN + 12, wide, 16,
                    Component.translatable("screen.gathering.builder.start_over"), this::startOver));
            sayWhatStartOverDoes();

            int searchWidth = Math.max(60, boxWidth - (PAGE_ARROW + PAGE_ARROW_GAP) * 2);
            this.searchBox = new EditBox(this.font, MARGIN, SEARCH_TOP, searchWidth, 16,
                    Component.translatable("screen.gathering.collection.search"));
            this.searchBox.setMaxLength(CollectionQuery.MOST_CHARACTERS);
            this.searchBox.setHint(
                    Component.translatable("screen.gathering.collection.search_hint"));
            this.searchBox.setValue(searching);
            // Typing marks the search dirty rather than sending one letter at a time. The
            // server drops a second search inside the same tick, and the one it dropped was
            // usually the last letter typed - so the grid sat there showing results for a
            // search the player had already finished changing.
            this.searchBox.setResponder(text -> typedAt = System.currentTimeMillis());
            addRenderableWidget(this.searchBox);

            // Not while Finish is owed an answer. Stepping off the screen mid-request is how the
            // answer used to go missing, and there is nothing to choose sleeves for once the deck
            // has been handed over.
            net.minecraft.client.gui.components.Button fromList = GatheringButtons.of(footer.fromList(),
                    Component.translatable("screen.gathering.builder.from_list"),
                    () -> this.minecraft.gui.setScreen(new DecklistImportScreen(where, this)));
            fromList.active = !waiting;
            addRenderableWidget(fromList);
            // Chosen while the deck is being built rather than after it exists, because a deck
            // handed over in somebody else's sleeves is a deck they have to go and fix.
            net.minecraft.client.gui.components.Button sleeves = GatheringButtons.of(footer.sleeves(),
                    Component.translatable("screen.gathering.deck.sleeves"),
                    () -> this.minecraft.gui.setScreen(
                            new SleeveScreen(sleeve, picked -> sleeve = picked, this)));
            sleeves.active = !waiting;
            addRenderableWidget(sleeves);
        }
        Rect earlier = pageArrow(footer, 0);
        this.previousButton = addRenderableWidget(GatheringButtons.arrow(
                earlier.x(), earlier.y(), earlier.width(), earlier.height(), Element.ARROW_LEFT,
                Component.translatable("screen.gathering.collection.previous_page"), () -> turnPage(-1)));
        Rect later = pageArrow(footer, 1);
        this.nextButton = addRenderableWidget(GatheringButtons.arrow(
                later.x(), later.y(), later.width(), later.height(), Element.ARROW_RIGHT,
                Component.translatable("screen.gathering.collection.next_page"), () -> turnPage(1)));
        addRenderableWidget(GatheringButtons.of(footer.cancel(),
                Component.translatable("gui.cancel"), this::onClose));
        this.finishButton = addRenderableWidget(GatheringButtons.of(footer.finish(),
                Component.translatable(fromPockets()
                        ? "screen.gathering.builder.add_them"
                        : "screen.gathering.builder.finish"),
                this::finish));
        this.finishButton.active = !waiting;

        sayWhichPagesThereAre();
        askFor(page);
    }

    // -------------------------------------------------------- closing and starting over

    /** What was being built here the last time this box was open. */
    private final DeckBuildDrafts.Draft kept;

    /** What Start over threw out, for as long as nothing has been picked since. */
    private DeckBuild thrownOut = DeckBuild.EMPTY;

    private static final int START_OVER = 74;

    private Button startOver;

    /**
     * Empties the deck, or puts back what the last press emptied.
     * <p>One button and no "are you sure". A question before every empty deck is a question in the way; a
     * press that can be taken back needs none.
     */
    private void startOver() {
        DeckBuild now = build;
        build = now.total() == 0 ? thrownOut : DeckBuild.EMPTY;
        thrownOut = now;
        saidBack = null;
        sayWhatStartOverDoes();
    }

    /** Says which of the two it does, and grays it where there is nothing to empty or put back. */
    private void sayWhatStartOverDoes() {
        if (startOver == null) {
            return;
        }
        boolean empty = build.total() == 0;
        startOver.active = !waiting && (!empty || thrownOut.total() > 0);
        startOver.setMessage(Component.translatable(empty && thrownOut.total() > 0
                ? "screen.gathering.builder.put_back"
                : "screen.gathering.builder.start_over"));
    }

    // ------------------------------------------------------------------ pages

    private static final int SEARCH_TOP = MARGIN + 32;
    private static final int PAGE_ARROW = 18;
    private static final int PAGE_ARROW_GAP = 2;

    private Button previousButton;
    private Button nextButton;

    /**
     * Where the arrows that turn the box's pages go: at the end of the search row, over the grid they turn.
     * <p>With no search row - cards out of your own pockets - they take the left of the foot instead, which
     * is empty then for the same reason.
     */
    private Rect pageArrow(dev.gathering.core.ui.BuilderFooter footer, int index) {
        int step = PAGE_ARROW + PAGE_ARROW_GAP;
        return fromPockets()
                ? new Rect(MARGIN + index * step, footer.cancel().y(), PAGE_ARROW, footer.cancel().height())
                : new Rect(boxPane().right() - PAGE_ARROW - (1 - index) * step, SEARCH_TOP, PAGE_ARROW, 16);
    }

    private void turnPage(int by) {
        int wanted = ListScroll.pageWithin(page + by, pages, 1);
        if (wanted != page) {
            askFor(wanted);
        }
    }

    /**
     * Grays the arrow with nowhere to go, and takes both away where one page is all there will ever be.
     * <p>Said again whenever a page arrives, because how many there are is the answer and not the question.
     */
    private void sayWhichPagesThereAre() {
        if (previousButton == null || nextButton == null) {
            return;
        }
        previousButton.active = page > 0;
        nextButton.active = page < pages - 1;
        previousButton.visible = !fromPockets() || pages > 1;
        nextButton.visible = previousButton.visible;
    }

    // ------------------------------------------------------------------ panes

    private Rect boxPane() {
        int across = Math.max(80, (int) ((this.width - MARGIN * 2 - GAP) * BOX_SHARE));
        int top = topBar();
        return new Rect(MARGIN, top, across, Math.max(1, this.height - bottomBar() - top));
    }

    /**
     * How much of the deck column the curve takes, including what it is called and the mana
     * values along its foot.
     * <p>Reported from a real session: "the bars in the deck building menu have seemingly no
     * purpose... it isn't immediately obvious what they are communicating." They were eight
     * bare columns, on the theory that a curve is read as a shape rather than as data. A
     * shape nobody can name is not read at all, so it says what it is and what its axis
     * counts, and costs eight more pixels of list to do it.
     */
    private static final int CURVE_HEIGHT = 40;

    /**
     * The line the curve's name sits on, and the shorter one its mana values sit on.
     * <p>A whole line for the name, because anything less and the letters come down over the
     * tops of the columns; the values are written half size, so they need half as much.
     */
    private static final int CURVE_TITLE = 9;
    private static final int CURVE_FOOT = 6;

    /** How small the mana values under the columns are written. */
    private static final float CURVE_FOOT_SCALE = 0.5f;

    private Rect deckPane() {
        Rect box = boxPane();
        return new Rect(box.right() + GAP, topBar(),
                Math.max(60, this.width - MARGIN - box.right() - GAP), box.height());
    }

    /**
     * The card grid in the box pane, fitted to it.
     * <p>The same rule the collection's own grid uses, for the same reason - the two are the
     * same thing in a narrower column, and a builder whose cards were a different size from
     * the collection's would look like a different feature.
     */
    private Grid grid() {
        // Inside the room the rings need, not flush with the pane. A commander's ring and a
        // hover ring are both drawn two pixels outside the cell, and a grid that started at
        // the pane's own edge put them on the box's wall - the same mistake the collection's
        // grid made with its stacks, in a screen where the ring is the only thing saying
        // which card is the commander.
        Rect pane = boxPane().shrink(RING_REACH);
        int cardWidth = Math.min(CARD_WIDTH_WANTED, pane.width());
        int cardHeight = CardShape.heightFor(cardWidth);
        if (cardHeight > pane.height()) {
            cardHeight = pane.height();
            cardWidth = CardShape.widthFor(cardHeight);
        }
        int forTwoRows = (pane.height() - GAP) / 2;
        if (cardHeight > forTwoRows && CardShape.heightFor(CARD_WIDTH_LEAST) <= forTwoRows) {
            cardHeight = forTwoRows;
            cardWidth = CardShape.widthFor(cardHeight);
        }
        int columns = Math.max(1, (pane.width() + GAP) / (cardWidth + GAP));
        int rowCount = Math.max(1, (pane.height() + GAP) / (cardHeight + GAP));
        return new Grid(cardWidth, cardHeight, columns, rowCount, pane.x(), pane.y());
    }

    /** The recessed box the card grid is drawn in, which nothing may spill out of. */
    Rect boxOnScreen() {
        Rect box = boxPane();
        return new Rect(box.x() - BOX_WALL, box.y() - BOX_WALL,
                box.width() + BOX_WALL * 2, box.height() + BOX_WALL * 2);
    }

    /** Everything one cell really covers: the cell, and the rings drawn outside it. */
    Rect drawnAt(int index) {
        Rect cell = grid().cellAt(index);
        return new Rect(cell.x() - RING_REACH, cell.y() - RING_REACH,
                cell.width() + RING_REACH * 2, cell.height() + RING_REACH * 2);
    }

    /** How many cells the grid is showing, for the same check. */
    int cellsThatFit() {
        return grid().cells();
    }

    private record Grid(int cardWidth, int cardHeight, int columns, int rows, int left, int top) {

        int cells() {
            return Math.max(1, columns * rows);
        }

        Rect cellAt(int index) {
            return new Rect(
                    left + (index % columns) * (cardWidth + GAP),
                    top + (index / columns) * (cardHeight + GAP),
                    cardWidth, cardHeight);
        }
    }

    // ----------------------------------------------------------------- asking

    private void askFor(int wanted) {
        if (fromPockets()) {
            readThePockets(Math.max(0, wanted));
            return;
        }
        query = query.searchingFor(searchBox == null ? query.text() : searchBox.getValue());
        ClientNetworking.send(new CollectionSearchPayload(
                where, query, false, Math.max(0, wanted), grid().cells(), true, ++asked));
    }

    /** When the search box last changed, or zero when nothing is waiting to be sent. */
    private long typedAt;

    /** Which search this screen is on, so an older answer can be told from the newest. */
    private int asked;

    /** How long after the last keystroke the search goes, which is about four ticks. */
    static final long SETTLES_AFTER_MILLIS = 200;

    @Override
    public void tick() {
        super.tick();
        sayWhatStartOverDoes();
        if (typedAt != 0 && System.currentTimeMillis() - typedAt >= SETTLES_AFTER_MILLIS) {
            typedAt = 0;
            askFor(0);
        }
        // Finish used to wait for ever. The button went inactive on the press and came back
        // only when the server answered, so a reply that never arrived left somebody looking
        // at a dead button with no reason given. Now the wait says so.
        //
        // It says so and nothing else. Finishing takes real cards off this player's shelves,
        // so the button stays inactive: a second press that turned out to be a second build
        // would be the mod taking them twice, and "no answer yet" is not "it did not happen".
        // Closing the screen is always available and costs nothing.
        if (waiting && pressed != null) {
            PendingWork.noteFor(pressed).ifPresent(note -> this.saidBack = note);
        }
    }

    /**
     * Drops this screen's outstanding request, which is not the same as canceling it.
     * <p>Whatever was asked for is still being done; there is simply nowhere left to show the
     * answer once this screen has gone.
     * <p>On {@code onClose} rather than on {@code removed}, because {@code removed} also fires for a
     * detour: opening Sleeves or From a list puts another screen in front of this one and comes back
     * to this same instance. Forgetting there threw away the answer to a Finish that was already in
     * flight, and the builder came back with Finish grayed out for ever, a full selection, and
     * nothing said - the deck having in fact been built. The only way out was Cancel.
     */
    @Override
    public void onClose() {
        PendingWork.forget(pressed);
        super.onClose();
    }

    @Override
    public void removed() {
        ClientHoverState.clear();
        if (!fromPockets()) {
            DeckBuildDrafts.keep(where, new DeckBuildDrafts.Draft(
                    build, nameBox == null ? kept.name() : nameBox.getValue(), sleeve));
        }
        super.removed();
    }

    /**
     * The loose cards this player is carrying, as rows for the grid.
     * <p>Read straight off the client's own inventory rather than asked for: it is already
     * here, it is at most thirty-six slots, and a round trip to be told what is in your own
     * pockets is a round trip that can be wrong.
     * <p>What is picked is still only a request. The server checks every card against that
     * player's real inventory before it moves anything - see PocketCards.
     */
    private void readThePockets(int wanted) {
        var player = net.minecraft.client.Minecraft.getInstance().player;
        if (player == null) {
            rows = List.of();
            return;
        }
        // One row per distinct card, counted, so four copies read as one entry saying four
        // rather than as four entries - which is how the collection shows them.
        java.util.Map<CardComponent, Integer> counted = new java.util.LinkedHashMap<>();
        for (net.minecraft.world.item.ItemStack stack : player.getInventory().getNonEquipmentItems()) {
            if (stack.isEmpty() || !(stack.getItem() instanceof dev.gathering.item.CardItem)) {
                continue;
            }
            dev.gathering.item.CardItem.cardOf(stack)
                    .map(CardComponent::faceUp)
                    .ifPresent(card -> counted.merge(card, stack.getCount(), Integer::sum));
        }
        List<CollectionPagePayload.Row> all = new ArrayList<>();
        counted.forEach((card, count) -> all.add(new CollectionPagePayload.Row(
                card, count, ClientCardCache.get().summary(card), count)));
        all.sort(java.util.Comparator.comparing(row -> row.about()
                .map(about -> about.front().name())
                .orElse("")));

        int perPage = Math.max(1, grid().cells());
        this.pages = Math.max(1, (all.size() + perPage - 1) / perPage);
        this.page = Math.max(0, Math.min(wanted, pages - 1));
        int from = Math.min(page * perPage, all.size());
        this.rows = List.copyOf(all.subList(from, Math.min(from + perPage, all.size())));
        sayWhichPagesThereAre();
    }

    /**
     * A page came back.
     * <p>Only if it answers the search this screen is on. Pages for older searches still
     * arrive - typing sends several and the server answers what it can - and drawing one of
     * them puts the results of two letters ago under a box that says something else.
     */
    public void accept(CollectionPagePayload payload) {
        if (where == null || !payload.where().equals(where)) {
            return;
        }
        if (payload.revision() != 0 && payload.revision() != asked) {
            return;
        }
        this.rows = payload.rows();
        this.page = payload.page();
        this.pages = payload.pages();
        sayWhichPagesThereAre();
    }


    // ---------------------------------------------------------------- editing

    private void add(CollectionPagePayload.Row row) {
        if (room() <= 0) {
            return;
        }
        buildCardOf(row).ifPresent(card -> {
            build = build.with(card);
            GatheringButtons.clickSound();
        });
    }

    /**
     * Every copy of this card that is still to be had, in one press.
     * <p>Shift-click, the same modifier the basic-land buttons use for the same reason: a
     * pool from a booster box has four of things in it, and four presses per card is what
     * made putting a deck together take all evening. It stops where the deck stops, so a
     * shift-click near the limit adds what fits rather than nothing.
     */
    private void addEvery(CollectionPagePayload.Row row) {
        int wanted = Math.min(leftInTheBox(row), room());
        if (wanted <= 0) {
            return;
        }
        buildCardOf(row).ifPresent(card -> {
            for (int one = 0; one < wanted; one++) {
                build = build.with(card);
            }
            GatheringButtons.clickSound();
        });
    }

    private void lead(CollectionPagePayload.Row row) {
        if (fromPockets()) {
            // The deck already exists and already has whatever command zone it has. Naming a
            // commander here would be naming one for a deck this screen is not building.
            return;
        }
        buildCardOf(row).ifPresent(card -> {
            // Whoever was leading goes back to the deck rather than out of the build - see
            // DeckBuild#led. Taking a commander out of the command zone altogether is the
            // command zone row's own menu, which is where a player looks for it.
            build = build.led(card);
            // The page the player was on. Naming a commander changes which cards are legal, so the
            // page is asked for again - but it was asked for as page one, and choosing a commander
            // from page four threw the list back to the start.
            askFor(page);
            GatheringButtons.clickSound();
        });
    }

    /**
     * What the pure layer needs, out of what the server sent.
     * <p>Empty for a card this client has never been told about, which is a card it also
     * cannot draw - so it is never one somebody has clicked on.
     */
    private Optional<BuildCard> buildCardOf(CollectionPagePayload.Row row) {
        CardSummary about = row.about().orElse(null);
        if (about == null) {
            return Optional.empty();
        }
        return row.card().scryfallId().map(printing -> new BuildCard(
                printing, about.oracleId(), about.front().name(), about.front().typeLine(),
                about.front().oracleText(), about.manaValue(), about.colorIdentity(),
                row.card().foil()));
    }

    private boolean isCommander(CollectionPagePayload.Row row) {
        return build.commander()
                .flatMap(card -> row.card().scryfallId().map(card.printing()::equals))
                .orElse(false);
    }

    /**
     * How many of this printing are still to be had, given what the deck has already taken.
     * <p>The box and the player's own pockets together, because that is the pool the server
     * built this page out of - see CollectionView.search. A count that only spoke for the box
     * would dim a card somebody is holding four of.
     */
    private int leftInTheBox(CollectionPagePayload.Row row) {
        return row.card().scryfallId()
                .map(printing -> row.count() - build.printingsOf(printing)
                        - build.commander()
                                .filter(card -> card.printing().equals(printing))
                                .map(card -> 1).orElse(0))
                .orElse(row.count());
    }

    private void finish() {
        // One press at a time. Nothing checked this, so two clicks while the first was in
        // flight submitted two builds - and the box, having handed the first deck over, made
        // the second out of whatever was left.
        if (waiting) {
            return;
        }
        List<CardComponent> cards = new ArrayList<>();
        for (BuildCard card : build.cards()) {
            cards.add(CardComponent.of(
                    dev.gathering.core.card.CardIdentity.ofPrinting(card.printing(), card.foil())));
        }
        List<CardComponent> beside = new ArrayList<>();
        for (BuildCard card : build.sideboard()) {
            beside.add(CardComponent.of(
                    dev.gathering.core.card.CardIdentity.ofPrinting(card.printing(), card.foil())));
        }
        if (fromPockets()) {
            // Adding to the deck already in hand rather than making one. Same screen, same
            // picking, different verb at the end of it.
            ClientNetworking.send(PocketCardsPayload.of(hand, cards));
            this.onClose();
            return;
        }
        this.pressed = PendingWork.sent();
        // The last press's refusal has nothing to say about this one.
        this.saidBack = null;
        ClientNetworking.send(new BuildDeckPayload(
                where,
                nameBox == null ? "" : nameBox.getValue(),
                "",
                cards,
                beside,
                build.commander().map(card -> CardComponent.of(
                        dev.gathering.core.card.CardIdentity.ofPrinting(
                                card.printing(), card.foil()))),
                sleeve,
                java.util.Optional.of(pressed)));
        // Not closed on the press. The server decides whether a deck was built - the box may
        // have gone, or the player stepped out of reach - and closing here threw the whole
        // selection away on a request that was refused. See onResult.
        this.waiting = true;
        if (finishButton != null) {
            finishButton.active = false;
        }
    }

    /** Whether Finish has been pressed and the server has not answered yet. */
    private boolean waiting;

    /** Which press is outstanding, so an answer to an older one is not acted on. */
    private java.util.UUID pressed;

    /** Kept so it can be grayed out while a press is outstanding. */
    private net.minecraft.client.gui.components.AbstractWidget finishButton;

    /** What the server said the last thing this screen asked for came to. */
    private net.minecraft.network.chat.Component saidBack;

    /**
     * The server has finished with the deck this screen asked it to build.
     * <p>Clean means the deck is in the player's hands, so the screen has done its job and
     * closes. Anything else leaves it open with the reason on it and the selection intact, so
     * the press can be made again once whatever went wrong is fixed.
     */
    public void onResult(dev.gathering.network.ImportResultPayload result) {
        if (!waiting) {
            return;
        }
        // An answer this builder acts on is an answer to this builder's own press. Not "an
        // answer that does not contradict it": an ordinary decklist import is sent without a
        // press on it at all, and both loaders hand the import result to whichever builder is
        // open - so somebody who started an import, walked away, opened a builder and pressed
        // Finish had the earlier import's answer close their builder as though it were theirs.
        // An absent id is not a match; it is somebody else's.
        if (pressed == null || !result.forRequest().filter(pressed::equals).isPresent()) {
            return;
        }
        if (result.cardCount() > 0) {
            PendingWork.confirmed(pressed);
        } else {
            PendingWork.refused(pressed, result.problems().isEmpty()
                    ? null
                    : net.minecraft.network.chat.Component.literal(result.problems().getFirst()));
        }
        PendingWork.forget(pressed);
        waiting = false;
        if (finishButton != null) {
            finishButton.active = true;
        }
        if (result.cardCount() > 0) {
            // It is a deck now, so there is nothing left to come back to.
            this.build = DeckBuild.EMPTY;
            this.onClose();
            return;
        }
        this.saidBack = result.problems().isEmpty()
                ? net.minecraft.network.chat.Component.translatable(
                        "screen.gathering.builder.not_built")
                : net.minecraft.network.chat.Component.literal(result.problems().get(0));
    }

    // --------------------------------------------------------------- drawing

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        Rect box = boxPane();
        Rect deck = deckPane();
        GatheringSprites.inset(graphics, box.x() - BOX_WALL, box.y() - BOX_WALL,
                box.width() + BOX_WALL * 2, box.height() + BOX_WALL * 2);
        GatheringSprites.panel(graphics, deck.x() - BOX_WALL, deck.y() - BOX_WALL,
                deck.width() + BOX_WALL * 2, deck.height() + BOX_WALL * 2);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        drawHeading(graphics);

        drawBox(graphics, mouseX, mouseY);
        drawDeck(graphics, mouseX, mouseY);
        drawFooter(graphics);

        if (menu != null) {
            menu.render(graphics, this.font, mouseX, mouseY);
        }

        // Last, so it goes over everything, and after drawDeck because that is what says
        // where the columns ended up this frame.
        List<Component> tip = tipForCurve(mouseX, mouseY);
        if (!tip.isEmpty()) {
            graphics.setTooltipForNextFrame(this.font, tip, java.util.Optional.empty(), mouseX, mouseY);
        }
    }

    /**
     * The line across the top: whose cards these are and which page of them this is, or what the server
     * said about the last Finish if it said no.
     * <p>One or the other. The refusal goes where the title is, because that is the line the eye is already
     * on when a press does nothing - and it was drawn on the line under it, which is the top of the name
     * box, so the two were written through each other.
     */
    private void drawHeading(GuiGraphicsExtractor graphics) {
        if (saidBack != null) {
            GuiText.draw(graphics, this.font, saidBack, MARGIN, MARGIN, this.width - MARGIN * 2, WARN);
            return;
        }
        int room = boxPane().width();
        if (pages > 1) {
            Component which = Component.translatable("screen.gathering.builder.page", page + 1, pages);
            int wide = Math.min(this.font.width(which), room / 2);
            GuiText.draw(graphics, this.font, which, boxPane().right() - wide, MARGIN, wide, DIM);
            room -= wide + GAP;
        }
        GuiText.draw(graphics, this.font,
                fromPockets() ? getTitle()
                        : label.isEmpty()
                                ? Component.translatable("screen.gathering.builder")
                                : Component.literal(label),
                MARGIN, MARGIN, room, TEXT);
    }

    private void drawBox(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        Grid grid = grid();
        CollectionPagePayload.Row over = null;
        int shown = Math.min(rows.size(), grid.cells());
        for (int index = 0; index < shown; index++) {
            CollectionPagePayload.Row row = rows.get(index);
            Rect cell = grid.cellAt(index);
            boolean hovered = cell.contains(mouseX, mouseY);
            int left = leftInTheBox(row);

            CardSummary about = row.about().orElse(null);
            if (about == null) {
                graphics.blit(RenderPipelines.GUI_TEXTURED, CardFaceRenderer.CARD_BACK, cell.x(), cell.y(), 0f, 0f,
                        cell.width(), cell.height(), cell.width(), cell.height());
            } else {
                CardInspectPanel.renderArt(graphics, about, row.card().flipped(),
                        cell.x(), cell.y(), cell.width(), cell.height());
            }
            // Everything of this card already in the deck: dimmed rather than removed, so the
            // grid does not reshuffle itself under the cursor every time a card goes in.
            if (left <= 0) {
                GatheringSprites.draw(graphics, Element.GHOST_TINT,
                        cell.x(), cell.y(), cell.width(), cell.height());
            }
            // The commander, marked where it sits in the box rather than only named in the
            // list. It is the one card on this screen with a job, and a player scanning the
            // grid for "which one did I pick" should not have to read the column opposite.
            if (isCommander(row)) {
                GatheringSprites.draw(graphics, Element.CHOSEN_RING,
                        cell.x() - 2, cell.y() - 2, cell.width() + 4, cell.height() + 4);
            }
            if (hovered) {
                GatheringSprites.draw(graphics, Element.HOVER_RING,
                        cell.x() - 2, cell.y() - 2, cell.width() + 4, cell.height() + 4);
                over = row;
            }
            if (left > 1) {
                Component many = Component.literal("x" + left);
                int wide = this.font.width(many) + 6;
                int line = this.font.lineHeight + 2;
                GatheringSprites.draw(graphics, Element.NAME_BACKDROP,
                        cell.right() - wide - 2, cell.bottom() - line - 2, wide, line);
                GuiText.drawFlushRight(graphics, this.font, many,
                        cell.right() - 5, cell.bottom() - line, 1f, COUNT_TEXT);
            }
        }
        ClientHoverState.setHovered(over == null
                ? net.minecraft.world.item.ItemStack.EMPTY
                : CardItem.of(over.card()));

        if (rows.isEmpty()) {
            GuiText.drawCentered(graphics, this.font,
                    Component.translatable("screen.gathering.collection.nothing_found"),
                    boxPane().x() + boxPane().width() / 2,
                    boxPane().y() + boxPane().height() / 2 - 4, boxPane().width() - 8, DIM);
        }
    }

    /**
     * The deck, in the piles it is read in, with the curve under it.
     * <p>Scrolled rather than paged: a decklist is one thing somebody reads top to bottom, and
     * a hundred-card deck in pages of twenty is four page turns to answer "how many lands".
     */
    private void drawDeck(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        Rect pane = deckPane();
        int curveHeight = CURVE_HEIGHT;
        regroupIfChanged();
        // The same rectangle the scroll limit is worked out from, so what can be scrolled to
        // and what is drawn are one answer.
        dev.gathering.core.ui.BuilderList layout = listLayout();

        graphics.text(this.font,
                fromPockets()
                        ? Component.translatable("screen.gathering.builder.picked",
                                build.total(), alreadyInTheDeck())
                        : Component.translatable(
                                "screen.gathering.builder.deck_total", build.deckTotal()),
                pane.x() + 2, pane.y(), TEXT, false);

        List<BuildCard> outside = outsideIdentity;
        if (!outside.isEmpty()) {
            GuiText.draw(graphics, this.font,
                    Component.translatable("screen.gathering.builder.off_color", outside.size()),
                    pane.x() + 2, pane.y() + ROW_HEIGHT, pane.width() - 4, WARN);
        }

        deckRows.clear();
        for (dev.gathering.core.ui.BuilderList.Line line : layout.lines(rowCounts(), deckScroll)) {
            Section section = sections.get(line.section());
            int y = line.y();
            if (line.isHeading()) {
                if (layout.shows(y)) {
                    GuiText.draw(graphics, this.font, section.heading(),
                            pane.x() + 2, y, pane.width() - 4, ACCENT);
                }
                continue;
            }
            DeckBuild.Row row = section.rows().get(line.row());
            Rect at = new Rect(pane.x(), y, pane.width(), ROW_HEIGHT);
            if (layout.shows(y)) {
                if (at.contains(mouseX, mouseY)) {
                    GatheringSprites.draw(graphics, Element.ROW_HOVER,
                            at.x(), at.y() - 1, at.width(), at.height());
                    ClientHoverState.setHovered(CardItem.of(CardComponent.of(
                            dev.gathering.core.card.CardIdentity.ofPrinting(
                                    row.card().printing(), row.card().foil()))));
                }
                graphics.text(this.font, Component.literal(row.count() + ""),
                        pane.x() + 3, y, DIM, false);
                GuiText.draw(graphics, this.font, Component.literal(row.card().name()),
                        pane.x() + 16, y, pane.width() - 20, TEXT);
            }
            deckRows.add(new DeckRow(at, row.card(), section.pile()));
        }

        drawCurve(graphics, new Rect(pane.x() + 2, layout.bottom() + 4,
                pane.width() - 4, curveHeight - 8));
    }

    /**
     * The mana curve: what it is called, eight columns, and the mana value under each.
     * <p>Named and labeled, because it was neither and a player could not tell what it was
     * saying. Still small - the point of a curve is the shape - but a shape with "Mana curve"
     * over it and 0 to 7+ along its foot answers "what am I looking at" in one glance, which
     * is the whole of what it was failing to do. How many cards are in a column is a hover
     * away rather than printed, because eight numbers over eight columns this size is a
     * thicket.
     */
    private void drawCurve(GuiGraphicsExtractor graphics, Rect area) {
        if (area.height() <= CURVE_TITLE + CURVE_FOOT || area.width() <= 0) {
            return;
        }
        GuiText.draw(graphics, this.font,
                Component.translatable("screen.gathering.builder.curve"),
                area.x(), area.y(), area.width(), DIM);

        Rect columns = new Rect(area.x(), area.y() + CURVE_TITLE,
                area.width(), area.height() - CURVE_TITLE - CURVE_FOOT);
        regroupIfChanged();
        int[] curve = this.curve;
        int tallest = 1;
        for (int count : curve) {
            tallest = Math.max(tallest, count);
        }
        int columnWidth = Math.max(1, columns.width() / DeckBuild.CURVE_BUCKETS);
        for (int at = 0; at < DeckBuild.CURVE_BUCKETS; at++) {
            int high = Math.round(columns.height() * (curve[at] / (float) tallest));
            int x = columns.x() + at * columnWidth;
            // The curve's own elements, not the progress bar's. A column stands up, and the
            // bar the set list draws only reads one way round - its ends are cut on the
            // diagonal and its light runs along the top.
            GatheringSprites.draw(graphics, Element.CURVE_TRACK,
                    x, columns.y(), columnWidth - 1, columns.height());
            if (high > 0) {
                GatheringSprites.draw(graphics, Element.CURVE_FILL,
                        x, columns.bottom() - high, columnWidth - 1, high);
            }
            GuiText.drawCenteredAt(graphics, this.font, footOf(at),
                    x + (columnWidth - 1) / 2, columns.bottom() + 1, CURVE_FOOT_SCALE, DIM);
        }
        curveArea = columns;
    }

    /** What goes under one column: its mana value, and "7+" under the one that shares. */
    private static Component footOf(int bucket) {
        return bucket == DeckBuild.CURVE_BUCKETS - 1
                ? Component.translatable("screen.gathering.builder.curve_top")
                : Component.literal(Integer.toString(bucket));
    }

    /**
     * How many cards are in the column under the cursor, said in words.
     * <p>The count is the one thing the shape cannot tell you, and it is only ever wanted for
     * the column you are looking at - so it is a hover rather than eight numbers printed over
     * eight columns a few pixels wide.
     */
    private List<Component> tipForCurve(int mouseX, int mouseY) {
        if (curveArea == null || !curveArea.contains(mouseX, mouseY)) {
            return List.of();
        }
        int columnWidth = Math.max(1, curveArea.width() / DeckBuild.CURVE_BUCKETS);
        int at = Math.clamp((mouseX - curveArea.x()) / columnWidth,
                0, DeckBuild.CURVE_BUCKETS - 1);
        return List.of(Component.translatable("screen.gathering.builder.curve_bucket",
                footOf(at), curve[at]));
    }

    /** Where the columns were last drawn, so the cursor can be asked which one it is over. */
    private Rect curveArea;

    private void drawFooter(GuiGraphicsExtractor graphics) {
        GuiText.drawWrappedCentered(graphics, this.font, hint(), this.width / 2,
                this.height - bottomBar() + GAP, this.width - MARGIN * 2, DIM);
    }

    /** Where each drawn deck row is, which card it named, and which pile it is in. */
    private record DeckRow(Rect at, BuildCard card, DeckBuild.Pile pile) {
    }

    private final List<DeckRow> deckRows = new ArrayList<>();

    /**
     * The part of the deck pane the list is drawn in, and the arithmetic that places it.
     * <p>Worked out once and used by the drawing, the hit test and the scroll limit, because
     * they disagreed: the list starts two rows down and the mana curve takes the bottom, and
     * the scroll limit subtracted four rows for both of them - eighteen pixels short. In a
     * long deck the last row could not be brought into view, and the one above it was drawn
     * under the curve. With a sideboard under the piles that gets worse rather than longer:
     * whatever the height is short by is exactly the part nobody can scroll to.
     */
    private dev.gathering.core.ui.BuilderList listLayout() {
        Rect pane = deckPane();
        int top = pane.y() + ROW_HEIGHT * 2;
        return new dev.gathering.core.ui.BuilderList(
                ROW_HEIGHT, top, Math.max(top, pane.bottom() - CURVE_HEIGHT));
    }

    /** The rectangle that window covers, for the hit tests that ask about a point. */
    private Rect listViewport() {
        dev.gathering.core.ui.BuilderList layout = listLayout();
        return new Rect(deckPane().x(), layout.top(), deckPane().width(), layout.height());
    }

    // ----------------------------------------------------------------- input

    /**
     * What each button does here, and why it is that one.
     * <p><b>Left-click is the act that repeats.</b> On the box it puts a card in the deck, and
     * on a row it takes that copy back out. Those are the two things somebody does a hundred
     * times while a deck comes together, so they cost one click and no modifier. Shift holds
     * the same meaning it holds everywhere else in this mod: every copy at once.
     * <p><b>Right-click names where else a card could go</b>, on a menu, in both halves of the
     * screen - the sideboard, the command zone, or back to the deck. One menu rather than a
     * modifier per destination, because a builder whose right-click means "make commander" is
     * a Commander deck builder, and the formats that live on their sideboard are the ones that
     * would notice. It is also what the deck screen's right-click already does, so the two
     * screens that move cards between piles move them the same way.
     */
    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        // An open menu gets first refusal on every click, including the ones that miss it.
        // Clicking away is how a menu is dismissed, and that click must not also do whatever
        // it landed on - which on this screen would be taking a card out of the deck.
        if (menu != null) {
            ContextMenu open = menu;
            menu = null;
            open.mouseClicked((int) mouseX, (int) mouseY);
            return true;
        }
        if (super.mouseClicked(event, doubled)) {
            return true;
        }
        return clickAt(mouseX, mouseY, button, event.hasShiftDown());
    }

    /**
     * A click on the box or the deck list, with the modifier said out loud.
     * <p>Split out from {@link #mouseClicked} so the harness can press shift as well as the
     * mouse: {@code hasShiftDown()} reads the window's real keyboard, which a scene driving
     * the client cannot set - and a shortcut nothing can press is a shortcut nothing checks.
     */
    boolean clickAt(double mouseX, double mouseY, int button, boolean shift) {
        int x = (int) mouseX;
        int y = (int) mouseY;

        Grid grid = grid();
        for (int index = 0; index < Math.min(rows.size(), grid.cells()); index++) {
            if (!grid.cellAt(index).contains(x, y)) {
                continue;
            }
            CollectionPagePayload.Row row = rows.get(index);
            if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
                menu = menuForBox(row, x, y);
            } else if (leftInTheBox(row) > 0) {
                if (shift) {
                    addEvery(row);
                } else {
                    add(row);
                }
            }
            return true;
        }

        // Inside the list before any row is asked about. Every row of the deck gets a hit
        // rectangle, including the ones scrolled above the top or below the fold - they are
        // only skipped when drawing - so a row nobody can see kept a strip of the screen and
        // the mana curve and the footer are drawn on top of exactly that strip. A click on
        // either removed a card from the deck, silently, with nothing under the pointer that
        // looked like a card at all.
        if (listViewport().contains(x, y)) {
            for (DeckRow row : deckRows) {
                if (!row.at().contains(x, y)) {
                    continue;
                }
                if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
                    menu = menuForRow(row, x, y);
                    return true;
                }
                build = build.without(row.card().printing(), row.pile());
                GatheringButtons.clickSound();
                return true;
            }
        }
        return false;
    }

    /**
     * Where else a card in the box could go: beside the deck, or in front of it.
     * <p>Not "to the deck" as well. Left-click is that already, and one act reachable two ways
     * one above the other is a menu answering a question it has just asked. The command zone
     * is left off the card that is already leading for the same reason - it is not a move.
     */
    private ContextMenu menuForBox(CollectionPagePayload.Row row, int x, int y) {
        if (fromPockets() || buildCardOf(row).isEmpty()) {
            // Adding to a deck already in hand. That deck has whatever command zone and
            // sideboard it has, and this screen is not the one that edits them.
            return null;
        }
        List<ContextMenu.Entry> entries = ContextMenu.entries();
        Component sideboard = Component.translatable("menu.gathering.move_to_sideboard");
        // Grayed rather than gone when there is no copy left to set aside, which is the same
        // answer a left-click gives a card the deck has already taken every copy of. A row
        // that disappears is a row somebody goes looking for.
        entries.add(leftInTheBox(row) > 0
                ? ContextMenu.Entry.of(sideboard,
                        () -> buildCardOf(row).ifPresent(card -> build = build.aside(card)))
                : ContextMenu.Entry.disabled(sideboard));
        if (!isCommander(row)) {
            entries.add(ContextMenu.Entry.of(
                    Component.translatable("menu.gathering.move_to_commanders"), () -> lead(row)));
        }
        return ContextMenu.at(this.font, x, y, this.width, this.height, entries);
    }

    /**
     * Where else a card already picked could go: every pile it is not already in.
     * <p>The deck screen's own menu, on the screen the deck is being built in, so a card
     * crosses between the piles the same way before a game as it does between games.
     */
    private ContextMenu menuForRow(DeckRow row, int x, int y) {
        if (fromPockets()) {
            return null;
        }
        List<ContextMenu.Entry> entries = ContextMenu.entries();
        for (DeckBuild.Pile destination : DeckBuild.Pile.values()) {
            if (destination == row.pile()) {
                continue;
            }
            entries.add(ContextMenu.Entry.of(
                    Component.translatable("menu.gathering.move_to_"
                            + destination.name().toLowerCase(java.util.Locale.ROOT)),
                    () -> build = build.moved(row.card(), row.pile(), destination)));
        }
        return ContextMenu.at(this.font, x, y, this.width, this.height, entries);
    }

    /** The menu opened by the last right-click, if one is open. Drawn over everything else. */
    private ContextMenu menu;

    /** The wheel over the box, which turns a page a notch and asks the server for each one. */
    private final WheelNotches boxWheel = new WheelNotches();

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amountX, double amountY) {
        if (deckPane().contains((int) mouseX, (int) mouseY)) {
            regroupIfChanged();
            deckScroll = listLayout().scrollWithin(
                    deckScroll - (int) (amountY * ROW_HEIGHT * 2), rowCounts());
            return true;
        }
        if (boxPane().contains((int) mouseX, (int) mouseY) && pages > 1) {
            turnPage(-boxWheel.turned(amountY));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, amountX, amountY);
    }

    // ------------------------------------------------------- for the harness

    /** How many cards the box pane is showing. */
    int showing() {
        return Math.min(rows.size(), grid().cells());
    }

    /** Clicks the nth card of the box pane, through the same path a mouse takes. */
    void clickCard(int index, int button) {
        clickCard(index, button, false);
    }

    /** The same, with shift held. */
    void clickCard(int index, int button, boolean shift) {
        Rect cell = grid().cellAt(index);
        clickAt(cell.centerX(), cell.centerY(), button, shift);
    }

    /** How many copies of the nth card are still to be had. For the harness. */
    int leftOf(int index) {
        return index < 0 || index >= rows.size() ? 0 : leftInTheBox(rows.get(index));
    }

    /** Whether this builder is over the player's own pockets rather than a box. */
    boolean overThePockets() {
        return fromPockets();
    }

    int deckSize() {
        return build.total();
    }

    /** How many cards the curve is counting - everything in the deck that is not a land. */
    int curveTotal() {
        int total = 0;
        regroupIfChanged();
        for (int count : curve) {
            total += count;
        }
        return total;
    }

    String commanderName() {
        return build.commander().map(BuildCard::name).orElse("");
    }

    /** How many cards are set aside, for the scripted run to check one landed there. */
    int sideboardSize() {
        return build.sideboard().size();
    }

    /**
     * Takes the entry with this label off the menu the last right-click opened.
     * <p>The way a player takes it rather than by calling what the entry would have called,
     * which would pass just as happily with the entry missing from the menu.
     *
     * @return false when no menu is open or it has no such entry
     */
    boolean pressMenuEntry(String label) {
        if (menu == null) {
            return false;
        }
        ContextMenu open = menu;
        menu = null;
        return open.press(label);
    }
}
