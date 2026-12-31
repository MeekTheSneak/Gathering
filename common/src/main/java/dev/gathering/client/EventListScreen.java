package dev.gathering.client;

import dev.gathering.core.ui.ListScroll;
import dev.gathering.core.ui.Rect;
import dev.gathering.core.ui.WheelNotches;
import dev.gathering.network.EventActionPayload;
import dev.gathering.network.EventListPayload;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * The tournaments on this server: running ones first, then the most recently finished, each a row
 * to open. Hosting a new one is offered when the list was opened at a Scorekeeper's Desk, which is
 * where a tournament is hosted and run from.
 * <p>Done goes back to whatever this was opened over, and out to the world when that was nothing -
 * which is what using a desk does. Every detour comes back; see {@link ChildScreen}.
 * <p>Client-only.
 */
public final class EventListScreen extends Screen {

    private static final int LABEL = 0xFFE8E4DC;
    private static final int DIM = 0xFF9A9690;
    private static final int GOOD = 0xFF8FD18F;
    private static final int PANEL_WIDTH = 380;
    private static final int MARGIN = 10;
    private static final int ROW = 22;
    private static final int PER_PAGE = 6;

    private List<EventListPayload.Summary> events;
    /** The desk the list was opened at, for hosting; null when opened by command. */
    private BlockPos desk;
    private Rect panel = Rect.NONE;
    private int page;
    private final WheelNotches wheel = new WheelNotches();
    private final FocusKeeper focus = new FocusKeeper();

    /** The screen this was opened over. Null means out to the world, which a desk opens it from. */
    private final Screen openedFrom;

    private EventListScreen(EventListPayload payload, Screen openedFrom) {
        super(Component.translatable("screen.gathering.events"));
        this.events = payload.events();
        this.desk = payload.hostAt().orElse(null);
        this.openedFrom = openedFrom;
    }

    public static void accept(EventListPayload payload) {
        Minecraft client = Minecraft.getInstance();
        if (client.gui.screen() instanceof EventListScreen open) {
            open.events = payload.events();
            open.desk = payload.hostAt().orElse(null);
            open.refresh();
        } else if (payload.show()) {
            client.gui.setScreen(new EventListScreen(payload, client.gui.screen()));
        }
    }

    /** Back to whatever opened it, rather than out to the world past everything in between. */
    @Override
    public void onClose() {
        if (openedFrom != null) {
            this.minecraft.gui.setScreen(openedFrom);
            return;
        }
        super.onClose();
    }

    /** The desk hosting from this list would be at, for the scripted client. */
    BlockPos desk() {
        return desk;
    }

    List<EventListPayload.Summary> events() {
        return events;
    }

    @Override
    protected void init() {
        int height = MARGIN * 2 + 16 + PER_PAGE * ROW + 24 + 22;
        int width = Math.min(PANEL_WIDTH, this.width - 20);
        panel = new Rect((this.width - width) / 2, Math.max(4, (this.height - height) / 2), width, Math.min(height, this.height - 8));
        int y = panel.y() + MARGIN + 16;
        // Kept to a page the list has: a refresh can leave fewer events than the page being read.
        page = ListScroll.pageWithin(page, events.size(), PER_PAGE);
        int from = page * PER_PAGE;
        for (int index = from; index < Math.min(events.size(), from + PER_PAGE); index++) {
            EventListPayload.Summary event = events.get(index);
            addRenderableWidget(focus.named("event:" + event.id(), GatheringButtons.of(panel.x() + MARGIN, y,
                    panel.width() - MARGIN * 2, ROW - 3,
                    Component.translatable("screen.gathering.events.row", event.name(),
                            Component.translatable("screen.gathering.event.kind." + event.kind()), event.format(),
                            Component.translatable("screen.gathering.event.phase." + event.phase()), event.players()),
                    () -> ClientNetworking.send(EventActionPayload.of(event.id(), EventActionPayload.Action.VIEW)))));
            y += ROW;
        }
        int bottom = panel.bottom() - MARGIN - 18;
        int quarter = (panel.width() - MARGIN * 2 - 12) / 4;
        var back = GatheringButtons.arrow(panel.x() + MARGIN, bottom, quarter, 18, GatheringSprites.Element.ARROW_LEFT,
                Component.translatable("screen.gathering.events.earlier"), () -> turnPage(-1));
        var forward = GatheringButtons.arrow(panel.x() + MARGIN + quarter + 4, bottom, quarter, 18,
                GatheringSprites.Element.ARROW_RIGHT, Component.translatable("screen.gathering.events.later"), () -> turnPage(1));
        // Grayed where there is no page to go to, rather than a press that does nothing.
        back.active = page > 0;
        forward.active = (page + 1) * PER_PAGE < events.size();
        addRenderableWidget(focus.named("page:back", back));
        addRenderableWidget(focus.named("page:forward", forward));
        var host = GatheringButtons.of(panel.x() + MARGIN + (quarter + 4) * 2, bottom, quarter, 18,
                Component.translatable("screen.gathering.events.host"),
                () -> this.minecraft.gui.setScreen(new EventCreateScreen(desk, this)));
        host.active = desk != null;
        if (desk == null) {
            host.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
                    Component.translatable("screen.gathering.events.host_at_a_desk")));
        }
        addRenderableWidget(focus.named("host", host));
        addRenderableWidget(focus.named("done", GatheringButtons.of(panel.x() + MARGIN + (quarter + 4) * 3, bottom, quarter, 18,
                Component.translatable("gui.done"), this::onClose)));
    }

    /** Built again with the keyboard left on the control it was on, whether a page turned or the list changed. */
    private void refresh() {
        focus.rebuild(this, this::rebuildWidgets, () -> "done");
    }

    private void turnPage(int by) {
        int wanted = ListScroll.pageWithin(page + by, events.size(), PER_PAGE);
        if (wanted != page) {
            page = wanted;
            refresh();
        }
    }

    /** The wheel turns the pages too, which is the first thing anybody tries on a list. */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!ListScroll.scrolls(events.size(), PER_PAGE)) {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        turnPage(-wheel.turned(scrollY));
        return true;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        GatheringSprites.panel(graphics, panel.x(), panel.y(), panel.width(), panel.height());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        GuiText.drawCentered(graphics, this.font, this.title, panel.x() + panel.width() / 2, panel.y() + 4,
                panel.width() - MARGIN * 2, LABEL);
        if (events.isEmpty()) {
            GuiText.drawCentered(graphics, this.font, Component.translatable("screen.gathering.events.none"),
                    panel.x() + panel.width() / 2, panel.y() + MARGIN + 30, panel.width() - MARGIN * 2, DIM);
        }
        GuiText.drawCentered(graphics, this.font, Component.translatable("screen.gathering.events.page", page + 1,
                        Math.max(1, (events.size() + PER_PAGE - 1) / PER_PAGE)),
                panel.x() + panel.width() / 2, panel.bottom() - MARGIN - 30, 100, GOOD);
    }

    @Override
    protected void extractBlurredBackground(GuiGraphicsExtractor graphics) {
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
