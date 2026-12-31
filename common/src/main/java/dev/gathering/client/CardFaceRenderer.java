package dev.gathering.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.gathering.Gathering;
import dev.gathering.item.CardComponent;
import dev.gathering.item.CardItem;
import dev.gathering.network.CardFaceSummary;
import dev.gathering.network.CardSummary;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Draws a card as the actual card, rather than as a generic icon.
 * <p>A card item in your hand shows its own printed face, fetched from Scryfall and cached
 * by this client. Turn it over and it shows the other side: the back face for a double-faced
 * card, and the card back for everything else.
 * <p><b>The card back is ours.</b> The mod ships no Wizards artwork - that is a pillar of the
 * project, not an oversight - so the back is our own design, and it is the seed of the sleeve
 * system: a card's back is the sleeve it sits in, dyeable and eventually player-supplied.
 * <p>Both loaders call this; only the plumbing that reaches it differs.
 * <p>Client-only.
 */
public final class CardFaceRenderer {

    /** Our own card back. Never a Wizards one. */
    public static final Identifier CARD_BACK =
            Identifier.fromNamespaceAndPath(Gathering.MOD_ID, "textures/card/back.png");

    /** Printed proportions, 2.5 by 3.5 inches, in the 1/16-block units item models use. */
    private static final float WIDTH = 0.64f;
    private static final float HEIGHT = WIDTH * (3.5f / 2.5f);
    private static final float HALF_THICKNESS = 0.002f;

    private static final int FULL_BRIGHT_UNUSED = OverlayTexture.NO_OVERLAY;

    private CardFaceRenderer() {
    }

    /**
     * What there is to draw of one card: the picture on its front, and the foil over it if it has one.
     * <p>Everything that decides how the card looks is in here and nothing else is, because the game keeps
     * the item icons it has drawn and draws one again only when this changes. A picture that has arrived, a
     * card turned over and a player turning effects down are each a different one of these; without that, a
     * card whose picture was still being fetched when its slot was first drawn would have been a card back
     * in that slot for good.
     *
     * @param front what is printed on the side toward the viewer
     * @param sheen how strongly the foil over it catches the light, from nothing to one hundred
     * @param grain which foil it is; see {@link #grainOf}
     */
    public record Look(Identifier front, int sheen, long grain) {
    }

    /**
     * How the card held in this stack looks right now.
     * <p>Always something card-shaped. A stack with no card on it - the blank from the
     * creative tab - shows as a card back, which is what a blank card is; drawing nothing
     * would make the item invisible in the creative menu.
     */
    public static Look lookOf(ItemStack stack) {
        Optional<CardComponent> card = CardItem.cardOf(stack);
        Identifier front = card.map(c -> textureForSide(c, c.flipped())).orElse(CARD_BACK);
        // A foil in the hand catches the light the same way one being read does. Only over a
        // printed face: the reverse of every card is its sleeve, and a sleeve is not foil -
        // nor is the sleeve a card falls back to while its picture is still being fetched.
        CardComponent foil = card.filter(CardComponent::foil)
                .filter(held -> !front.equals(CARD_BACK))
                .orElse(null);
        // The player's own strength for it, and nothing at all at zero rather than a sheen nobody can see:
        // the point of turning an effect down to nothing is that the work stops happening, not that it
        // happens invisibly. A holographic layer that moves as you walk past is exactly the sort of thing
        // somebody may want less of without wanting plain cards.
        int strength = foil == null ? 0 : Math.clamp(ClientSettings.effectIntensity(), 0, 100);
        return new Look(front, strength, strength == 0 ? 0L : grainOf(foil));
    }

    /** Draws a card that looks like this, in the one-by-one space an item is drawn in. */
    public static void submit(Look look, PoseStack poseStack, SubmitNodeCollector nodes, int packedLight) {
        submit(look, poseStack, nodes, packedLight, 0);
    }

    /** The same, with a line around it in this color when it glows - a dropped card somebody has marked - or 0. */
    static void submit(Look look, PoseStack poseStack, SubmitNodeCollector nodes, int packedLight, int outline) {
        poseStack.pushPose();
        // Item models are drawn in a 1x1 space with the origin at a corner; center the card.
        poseStack.translate(0.5f, 0.5f, 0.5f);

        submitFace(nodes, poseStack, look.front(), packedLight, HALF_THICKNESS);
        if (look.sheen() > 0) {
            submitSheen(nodes, poseStack, look);
        }
        // The reverse is always the sleeve, never the printed face behind it. Think of every
        // card as sleeved: the back of a sleeve is opaque.
        //
        // This is not only a look. A face-down card has to be unreadable from *every* angle,
        // or an opponent can walk round behind it and read what the visibility rules went to
        // such lengths to withhold. Making the two sides complementary would put the card's
        // face on the back of a face-down card, which is a hole in the one security property
        // this mod has.
        submitFace(nodes, poseStack, CARD_BACK, packedLight, -HALF_THICKNESS);
        if (outline != 0) {
            // One shape seen from either side, so the back's does for both.
            RenderTypes.entityCutoutCull(CARD_BACK).outline().ifPresent(around -> {
                submitFace(nodes, poseStack, around, packedLight, HALF_THICKNESS, outline);
                submitFace(nodes, poseStack, around, packedLight, -HALF_THICKNESS, outline);
            });
        }

        poseStack.popPose();
    }

    /**
     * Draws a card back, and nothing else, at the origin of whatever pose is current.
     * <p>For the fan a seated player holds: what the room sees of somebody's hand is the backs,
     * and it has to stay that way whatever anybody later changes about the thing drawing it.
     * <p><b>This signature is the boundary.</b> It takes no card, no stack, no view - there is
     * nothing here that could carry an identity, so no path from the hand-of-cards layer can
     * reach one however that layer is rewritten. The visibility rules send another seat's hand as
     * a count and this draws a count's worth of backs; the two halves of that agreement are a
     * type signature rather than a promise in a comment.
     * <p>Both sides, and both of them the back. A single quad is invisible from behind, so a fan
     * drawn with one was a hand that existed from the owner's chair and nowhere else - which is
     * the opposite of what a hand of cards held up at a table is for. Drawing the same back on
     * both faces is also the safe way round: there is no angle anybody can get to where a card in
     * somebody's hand shows anything but its back.
     */
    public static void submitBack(PoseStack poseStack, SubmitNodeCollector nodes, int packedLight) {
        submitFace(nodes, poseStack, CARD_BACK, packedLight, HALF_THICKNESS);
        submitFace(nodes, poseStack, CARD_BACK, packedLight, -HALF_THICKNESS);
    }

    /**
     * Where a card reaches in the space it is drawn in: its four corners.
     * <p>What the game measures an item by, to know how much of a slot it fills.
     */
    public static void extents(Consumer<Vector3fc> corners) {
        for (float across : new float[] {-WIDTH / 2f, WIDTH / 2f}) {
            for (float up : new float[] {-HEIGHT / 2f, HEIGHT / 2f}) {
                corners.accept(new Vector3f(0.5f + across, 0.5f + up, 0.5f));
            }
        }
    }

    /**
     * The texture for one side of a card.
     * <p>A double-faced card genuinely has two printed sides, so turning one over shows its
     * other face. Everything else has a front and a back, and its back is the sleeve it sits
     * in - our own artwork, never Wizards'.
     * <p>Art that has not been fetched yet falls back to the back rather than to nothing, so a
     * hand of cards looks like a hand of cards while it loads.
     * <p>Note that {@code flipped} currently means two things at once: "show me the other
     * printed side" for a double-faced card, and "this card is face down" for everything
     * else. That is the right shape for a card in hand. When the table arrives and face-down
     * becomes a zone-level fact with a marker attached, the two will want separating.
     *
     * @param reverseSide false for the printed front, true for whatever is on the other side
     */
    static Identifier textureForSide(CardComponent card, boolean reverseSide) {
        Optional<CardSummary> summary = ClientCardCache.get().summary(card);
        if (summary.isEmpty()) {
            return CARD_BACK;
        }

        CardSummary details = summary.get();
        Optional<CardFaceSummary> face = reverseSide
                ? details.back()
                : Optional.of(details.front());
        if (face.isEmpty()) {
            // No other side: an ordinary card, so this side is its sleeve.
            return CARD_BACK;
        }

        return face.get().readableImage()
                .flatMap(url -> ClientCardImages.get().texture(url))
                .orElse(CARD_BACK);
    }

    /**
     * The holographic layer over a foil's printed face.
     * <p>Reported as a foil in the hand rendering as a flat picture. The shine already
     * existed for a card being read on a screen; what it had no way to know out here is which
     * way the card is turned, because there is no cursor and there are many cards at once -
     * a hand, a slot, an item frame across the room. So it is read off the card's own pose:
     * how far each of its axes has tilted toward the camera is exactly the rake the sheen
     * wants, per card, with nothing shared between them.
     * <p>Untextured translucent quads on the main target, which is what {@code debugQuads}
     * is - vanilla's name for the state rather than a debugging tool. Drawn just in front of
     * the face so it lies on the picture rather than fighting it.
     */
    private static void submitSheen(SubmitNodeCollector nodes, PoseStack poseStack, Look look) {
        nodes.submitCustomGeometry(poseStack, RenderTypes.debugQuads(), (posed, consumer) -> {
            Matrix4f pose = posed.pose();
            FoilSheen.paintFlat(
                    consumer, pose,
                    WIDTH / 2f, HEIGHT / 2f, HALF_THICKNESS * SHEEN_LIFT,
                    // The z parts of the card's own axes once posed: zero when an axis lies
                    // across the view, one when it points at the eye. Turning the card, or
                    // walking round it, moves both - which is the whole of what a foil answers to.
                    pose.m20(), pose.m21(),
                    look.grain(), SHEEN_COLUMNS, SHEEN_ROWS, look.sheen() / 100f);
        });
    }

    /**
     * A number that belongs to this printing, so two foils on a table do not glitter alike.
     * <p>The same one the reading screen uses, from the same id, so a card picked up off the
     * felt has the grain it had a moment ago on the board.
     */
    private static long grainOf(CardComponent card) {
        return card.scryfallId()
                .map(id -> id.getMostSignificantBits() ^ id.getLeastSignificantBits())
                .orElseGet(() -> card.customId().map(String::hashCode).orElse(0).longValue());
    }

    /** How far in front of the face the sheen lies, in half-thicknesses. Enough not to fight. */
    private static final float SHEEN_LIFT = 1.5f;

    /**
     * How finely the sheen is cut up on a card held in the hand.
     * <p>Far coarser than the reading screen's, which is twenty-six by thirty-six: this card
     * is an inch of screen, and a full inventory of foils at the reading mesh would be tens
     * of thousands of quads a frame for a shimmer nobody can resolve.
     */
    private static final int SHEEN_COLUMNS = 7;
    private static final int SHEEN_ROWS = 10;

    /**
     * One textured quad.
     * <p>Two of them back to back with a hair of separation, rather than one double-sided
     * quad, so the card has a front and a back and neither z-fights with the other.
     */
    private static void submitFace(
            SubmitNodeCollector nodes, PoseStack poseStack, Identifier texture, int packedLight, float z) {
        submitFace(nodes, poseStack, RenderTypes.entityCutoutCull(texture), packedLight, z, 0xFFFFFFFF);
    }

    private static void submitFace(
            SubmitNodeCollector nodes, PoseStack poseStack, RenderType drawnAs, int packedLight, float z, int color) {
        nodes.submitCustomGeometry(poseStack, drawnAs, (posed, consumer) -> face(consumer, posed, packedLight, z, color));
    }

    private static void face(VertexConsumer consumer, PoseStack.Pose pose, int packedLight, float z, int color) {
        float left = -WIDTH / 2f;
        float right = WIDTH / 2f;
        float bottom = -HEIGHT / 2f;
        float top = HEIGHT / 2f;
        float normal = z >= 0 ? 1f : -1f;

        if (z >= 0) {
            vertex(consumer, pose, left, bottom, z, 0f, 1f, packedLight, normal, color);
            vertex(consumer, pose, right, bottom, z, 1f, 1f, packedLight, normal, color);
            vertex(consumer, pose, right, top, z, 1f, 0f, packedLight, normal, color);
            vertex(consumer, pose, left, top, z, 0f, 0f, packedLight, normal, color);
        } else {
            // Wound the other way so the back face is not culled, and mirrored so the back
            // reads the right way round rather than as a mirror image.
            vertex(consumer, pose, right, bottom, z, 0f, 1f, packedLight, normal, color);
            vertex(consumer, pose, left, bottom, z, 1f, 1f, packedLight, normal, color);
            vertex(consumer, pose, left, top, z, 1f, 0f, packedLight, normal, color);
            vertex(consumer, pose, right, top, z, 0f, 0f, packedLight, normal, color);
        }
    }

    private static void vertex(
            VertexConsumer consumer, PoseStack.Pose pose,
            float x, float y, float z, float u, float v, int packedLight, float normal, int color) {
        consumer.addVertex(pose, x, y, z)
                .setColor(color)
                .setUv(u, v)
                .setOverlay(FULL_BRIGHT_UNUSED)
                .setLight(packedLight)
                .setNormal(0f, 0f, normal);
    }
}
