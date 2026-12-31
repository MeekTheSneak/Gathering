package dev.gathering.block;

import dev.gathering.item.GatheringContent;
import dev.gathering.server.SavedTags;
import dev.gathering.server.events.EventBoard;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Which tournament a Scorekeeper's Desk is the desk of, and the label floating over it.
 * <p>Only the tournament is saved: the event keeps the rest. The label - the tournament's name
 * and where it has got to - is worked out again from the event once a second and sent to clients
 * when it changes, so a desk whose tournament finished, was canceled or was deleted while its
 * chunk was unloaded says so the moment anybody is near it.
 */
public class ScorekeepersDeskBlockEntity extends BlockEntity {

    public static final String ID = "scorekeepers_desk";
    private static final String EVENT_KEY = "event";
    private static final String LABEL_KEY = "label";

    /**
     * What the label says. An empty name is no label.
     *
     * @param phase  the tournament's phase, lower case, as its lang key names it
     * @param winner the winner's name once it has finished, or blank
     */
    public record Label(String name, String phase, int round, int rounds, String winner) {

        public static final Label NONE = new Label("", "", 0, 0, "");

        public boolean isShown() {
            return !name.isEmpty();
        }

        static Label of(EventBoard.DeskLabel event) {
            if (event.phase() == dev.gathering.core.tournament.Tournament.Phase.CANCELLED) {
                return NONE;
            }
            String phase = event.phase().name().toLowerCase(java.util.Locale.ROOT);
            // "Sign up here" only where signing up happens: a desk the tournament's sign-up has moved
            // away from says the tournament is signing up, and not that it is here.
            if (event.phase() == dev.gathering.core.tournament.Tournament.Phase.SIGNUP && !event.signsUpHere()) {
                phase = "signup_elsewhere";
            }
            if (event.timeCalled()) {
                phase = "time";
            }
            return new Label(event.name(), phase, event.round(), event.rounds(), event.winner());
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("name", name);
            tag.putString("phase", phase);
            tag.putInt("round", round);
            tag.putInt("rounds", rounds);
            tag.putString("winner", winner);
            return tag;
        }

        static Label load(CompoundTag tag) {
            return new Label(tag.getStringOr("name", ""), tag.getStringOr("phase", ""), tag.getIntOr("round", 0), tag.getIntOr("rounds", 0),
                    tag.getStringOr("winner", ""));
        }
    }

    private UUID event;
    private Label label = Label.NONE;
    private boolean timeCalled;
    private boolean toldSinceLoad;
    private Label drawnLabel;
    private Object drawnLines;

    public ScorekeepersDeskBlockEntity(BlockPos pos, BlockState state) {
        super(GatheringContent.SCOREKEEPERS_DESK_ENTITY.get(), pos, state);
    }

    public Optional<UUID> event() {
        return Optional.ofNullable(event);
    }

    public Label label() {
        return label;
    }

    /** Whether the round its tournament is playing has had time called. What a comparator reads. Server side. */
    public boolean timeCalled() {
        return timeCalled;
    }

    /** A label shown without a tournament behind it, for a scene that teaches the desk. Client side only. */
    public void showLabel(Label shown) {
        label = shown == null ? Label.NONE : shown;
    }

    public void runs(UUID tournament) {
        if (tournament == null ? event != null : !tournament.equals(event)) {
            event = tournament;
            setChanged();
            if (level instanceof ServerLevel server) {
                refreshLabel(server);
            }
        }
    }

    /** Once a second, on the server: the label brought up to date with the tournament. */
    static void serverTick(ServerLevel level, BlockPos pos, ScorekeepersDeskBlockEntity desk) {
        if ((level.getGameTime() + pos.asLong()) % 20 == 0) {
            desk.refreshLabel(level);
        }
    }

    void refreshLabel(ServerLevel level) {
        boolean called = EventBoard.labelAtDesk(level, worldPosition).map(EventBoard.DeskLabel::timeCalled).orElse(false);
        // And once after loading whatever it is: a comparator keeps the strength it had when its
        // chunk was saved, and the round may have ended - or not - while nobody was here.
        if (called != timeCalled || !toldSinceLoad) {
            toldSinceLoad = true;
            timeCalled = called;
            level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
        }
        Label now = labelNow(level);
        if (!now.equals(label)) {
            label = now;
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private Label labelNow(ServerLevel level) {
        return EventBoard.labelAtDesk(level, worldPosition).map(Label::of).orElse(Label.NONE);
    }

    /** What the renderer draws, kept until the label changes rather than built every frame. Client side. */
    public <T> T linesFor(java.util.function.Function<Label, T> lines) {
        if (drawnLabel != label) {
            drawnLabel = label;
            drawnLines = lines.apply(label);
        }
        @SuppressWarnings("unchecked")
        T kept = (T) drawnLines;
        return kept;
    }

    /**
     * Signing up moves with the desk: a registration point left where a desk used to be is a spot in
     * the middle of the floor players are told to walk to.
     */
    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level instanceof ServerLevel server) {
            dev.gathering.server.events.Events.deskRemoved(server, pos);
        }
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        CompoundTag tag = new CompoundTag();
        if (event != null) {
            SavedTags.putUuid(tag, EVENT_KEY, event);
            // Where and when this was written down, so a copy loaded from it in the same tick - a desk
            // carried onto a ship - can say where it came from. See Events.deskArrived.
            if (level != null && !level.isClientSide()) {
                tag.putLong(SAVED_AT_KEY, worldPosition.asLong());
                tag.putLong(SAVED_TICK_KEY, level.getGameTime());
            }
        }
        SavedTags.write(output, tag);
    }

    private static final String SAVED_AT_KEY = "saved_at";
    private static final String SAVED_TICK_KEY = "saved_tick";

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        CompoundTag tag = SavedTags.read(input);
        event = SavedTags.hasUuid(tag, EVENT_KEY) ? SavedTags.uuid(tag, EVENT_KEY) : null;
        // Loaded into a level already, from a save made this tick somewhere else: a mover put this
        // desk here (Sable puts a block entity in place before reading its data into it). Whether it
        // was carried or copied is known only when the old desk goes, so that is only noted here.
        if (event != null && level instanceof ServerLevel server && tag.contains(SAVED_AT_KEY)
                && tag.getLongOr(SAVED_TICK_KEY, 0L) == server.getGameTime()
                && tag.getLongOr(SAVED_AT_KEY, 0L) != worldPosition.asLong()) {
            dev.gathering.server.events.Events.deskArrived(server, BlockPos.of(tag.getLongOr(SAVED_AT_KEY, 0L)), worldPosition);
        }
        // Only in what is sent to clients; on the server it is worked out again from the event.
        label = tag.contains(LABEL_KEY) ? Label.load(tag.getCompoundOrEmpty(LABEL_KEY)) : Label.NONE;
    }

    /** The label, and nothing else: which tournament a desk runs is the server's business. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        // Worked out now, not only on the tick: a desk that has just loaded, or stands beyond the
        // distance the server ticks at while inside the distance it is seen from, would otherwise be
        // sent with no label or an old one.
        // Into the tag only, not the field: the field is what the next refresh compares against to
        // decide whether everybody already watching needs telling.
        Label sent = level instanceof ServerLevel server ? labelNow(server) : label;
        CompoundTag tag = new CompoundTag();
        tag.put(LABEL_KEY, sent.save());
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
