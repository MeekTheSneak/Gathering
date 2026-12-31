package dev.gathering.client;

import dev.gathering.core.tournament.EventDraft;
import dev.gathering.core.tournament.PrizeOffer;
import dev.gathering.core.ui.ListScreenLayout;
import dev.gathering.core.ui.ListScroll;
import dev.gathering.core.ui.Rect;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * The prizes for a tournament that does not exist yet: a place, and what the host is holding for it.
 * <p>The same gesture the host's own tab uses once the event is running - hold the prize, choose the
 * place, put it up - so there is one way to put a prize up rather than two. What is written down is
 * the hotbar slot rather than the item, because until Create is pressed there is nothing to hand the
 * item to; each row is drawn from the host's own inventory every frame, so a slot they have since
 * emptied reads as empty here rather than quietly promising something else.
 * <p>Client-only.
 */
public final class EventPrizeScreen extends ChildScreen {

    private static final int LABEL = 0xFFE8E4DC;
    private static final int DIM = 0xFF9A9690;
    private static final int WARN = 0xFFE0B15A;
    private static final int PANEL_WIDTH = 300;
    private static final int MARGIN = 10;
    private static final int ROW = 18;
    private static final int GAP = 4;
    private static final int LINE = 11;

    private final Consumer<EventDraft> chosen;
    private EventDraft draft;
    private int place = 1;
    private Rect panel = Rect.NONE;
    private Rect track = Rect.NONE;
    private String said = "";

    /** The first prize showing, and how many there is room for. A hotbar of prizes is taller than a small window. */
    private int scroll;
    private int showing;
    private final FocusKeeper focus = new FocusKeeper();

    /** Everything on the panel but the prizes: the title, the place, what is held, the way out and the gaps. */
    private static final int AROUND = MARGIN + ROW + GAP + GAP + ROW + GAP + LINE + GAP + ROW + MARGIN;

    public EventPrizeScreen(Screen back, EventDraft draft, Consumer<EventDraft> chosen) {
        super(Component.translatable("screen.gathering.event.prizes"), back);
        this.draft = draft;
        this.chosen = chosen;
    }

    /** What the line under the rows said last frame. For the scripted harness. */
    String said() {
        return said;
    }

    EventDraft draft() {
        return draft;
    }

    private void choose(EventDraft wanted) {
        draft = wanted;
        chosen.accept(wanted);
        refresh();
    }

    /** Built again with the keyboard left on the control it was on: the place is stepped a press at a time. */
    private void refresh() {
        focus.rebuild(this, this::rebuildWidgets, () -> "done");
    }

    private void add(String name, net.minecraft.client.gui.components.Button button) {
        addRenderableWidget(focus.named(name, button));
    }

    @Override
    protected void init() {
        // As many prizes as leave room for the rest of the panel, and the others a turn of the wheel away.
        // Laid out one after another whatever the window, seven of them put Done off the bottom of it.
        showing = Math.clamp((this.height - 8 - AROUND) / (ROW + GAP), 1, Math.max(1, draft.prizes().size()));
        scroll = ListScroll.within(scroll, draft.prizes().size(), showing);
        boolean scrolls = ListScroll.scrolls(draft.prizes().size(), showing);
        int height = AROUND + showing * (ROW + GAP);
        int width = Math.min(PANEL_WIDTH, this.width - MARGIN * 2);
        panel = new Rect((this.width - width) / 2, Math.max(4, (this.height - height) / 2), width,
                Math.min(height, this.height - 8));
        int x = panel.x() + MARGIN;
        int inner = panel.width() - MARGIN * 2;
        int y = panel.y() + MARGIN + ROW;

        track = scrolls
                ? new Rect(panel.right() - MARGIN - ListScreenLayout.SCROLLBAR, y, ListScreenLayout.SCROLLBAR,
                        showing * (ROW + GAP) - GAP)
                : Rect.NONE;
        int rowEnd = scrolls ? track.x() - ListScreenLayout.SCROLLBAR_GAP : panel.right() - MARGIN;
        int takeDown = Math.min(inner / 3, this.font.width(Component.translatable("screen.gathering.event.take_down")) + 12);
        for (int index = scroll; index < Math.min(draft.prizes().size(), scroll + showing); index++) {
            int which = index;
            add("take_down:" + index, GatheringButtons.of(rowEnd - takeDown, y + (index - scroll) * (ROW + GAP), takeDown, ROW,
                    Component.translatable("screen.gathering.event.take_down"),
                    () -> choose(draft.withoutPrize(which))));
        }
        y += showing * (ROW + GAP) + GAP;

        // The place, with a step either side, and Put up beside it: the whole row is one gesture.
        int step = 20;
        add("place:less", GatheringButtons.of(x, y, step, ROW, Component.literal("-"), () -> {
            place = Math.max(1, place - 1);
            refresh();
        }));
        add("place:more", GatheringButtons.of(x + step + GAP + 56 + GAP, y, step, ROW, Component.literal("+"), () -> {
            place = Math.min(PrizeOffer.LOWEST_PLACE, place + 1);
            refresh();
        }));
        placeAt = new int[] {x + step + GAP + 28, y + (ROW - this.font.lineHeight) / 2 + 1};
        int putUp = panel.right() - MARGIN - (x + step * 2 + GAP * 3 + 56 + GAP);
        var press = GatheringButtons.of(x + step * 2 + GAP * 3 + 56, y, putUp, ROW,
                Component.translatable("screen.gathering.event.put_up"), this::putUp);
        press.active = !held().isEmpty() && draft.prizes().size() < PrizeOffer.HOTBAR_SLOTS;
        add("put_up", press);
        y += ROW + GAP + LINE + GAP;

        add("done", GatheringButtons.of(x, y, inner, ROW, Component.translatable("gui.done"), this::onClose));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!ListScroll.scrolls(draft.prizes().size(), showing)) {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        int wanted = ListScroll.after(scroll, draft.prizes().size(), showing, scrollY);
        if (wanted != scroll) {
            scroll = wanted;
            refresh();
        }
        return true;
    }

    private int[] placeAt = {0, 0};

    /** What the host is holding: the prize this would put up. */
    private ItemStack held() {
        var player = Minecraft.getInstance().player;
        return player == null ? ItemStack.EMPTY : player.getInventory().getSelectedItem();
    }

    private void putUp() {
        var player = Minecraft.getInstance().player;
        if (player == null || held().isEmpty()) {
            return;
        }
        // A new one goes at the foot of the list, so the list goes there to show it.
        scroll = draft.prizes().size();
        choose(draft.withPrize(new PrizeOffer(place, player.getInventory().getSelectedSlot(),
                net.minecraft.core.registries.BuiltInRegistries.ITEM
                        .getKey(player.getInventory().getSelectedItem().getItem()).toString())));
    }

    /** What is in the slot a prize was promised from, right now. */
    private ItemStack inSlot(PrizeOffer offer) {
        var player = Minecraft.getInstance().player;
        return player == null ? ItemStack.EMPTY : player.getInventory().getItem(offer.slot());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        GatheringSprites.panel(graphics, panel.x(), panel.y(), panel.width(), panel.height());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        int x = panel.x() + MARGIN;
        int inner = panel.width() - MARGIN * 2;
        GuiText.drawCentered(graphics, this.font, this.title, panel.x() + panel.width() / 2, panel.y() + 4, inner, LABEL);
        int y = panel.y() + MARGIN + ROW + (ROW - this.font.lineHeight) / 2 + 1;
        int names = inner - inner / 3 - GAP
                - (track.isEmpty() ? 0 : ListScreenLayout.SCROLLBAR + ListScreenLayout.SCROLLBAR_GAP);
        for (PrizeOffer offer : draft.prizes().subList(
                Math.min(scroll, draft.prizes().size()), Math.min(draft.prizes().size(), scroll + showing))) {
            ItemStack stack = inSlot(offer);
            Component row = stack.isEmpty()
                    ? Component.translatable("screen.gathering.event.prize_empty", offer.place())
                    : Component.translatable("screen.gathering.event.prize_row", offer.place(), stack.getCount(),
                            stack.getHoverName());
            GuiText.draw(graphics, this.font, row, x, y, names, stack.isEmpty() ? WARN : LABEL);
            y += ROW + GAP;
        }
        if (draft.prizes().isEmpty()) {
            GuiText.draw(graphics, this.font, Component.translatable("screen.gathering.event.prizes_none"), x, y, names, DIM);
        }
        GuiText.drawCentered(graphics, this.font, Component.translatable("screen.gathering.event.prize_for", place),
                placeAt[0], placeAt[1], 56, LABEL);
        ItemStack holding = held();
        Component line = holding.isEmpty()
                ? Component.translatable("message.gathering.event.hold_a_prize")
                : Component.translatable("screen.gathering.event.prize_held", holding.getCount(), holding.getHoverName());
        GuiText.drawCentered(graphics, this.font, line, panel.x() + panel.width() / 2,
                panel.bottom() - MARGIN - ROW - GAP - LINE, inner, holding.isEmpty() ? WARN : DIM);
        said = line.getString();
        ListScrollbar.draw(graphics, track, scroll, showing, draft.prizes().size());
    }
}
