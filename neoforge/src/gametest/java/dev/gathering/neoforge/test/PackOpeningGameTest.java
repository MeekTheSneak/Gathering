package dev.gathering.neoforge.test;

import dev.gathering.core.booster.BoosterConfig;
import dev.gathering.core.booster.BoosterSheet;
import dev.gathering.core.booster.BoosterVariant;
import dev.gathering.core.booster.MtgjsonCollation;
import dev.gathering.core.booster.OpenedPack;
import dev.gathering.core.card.CardIdentity;
import dev.gathering.core.card.CardMetadata;
import dev.gathering.core.card.Rarity;
import dev.gathering.server.PackOpening;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTestHelper;

/**
 * Which pack gets opened, and whether one may be at all.
 * <p>The drawing itself is checked where it is pure. What is here is the part that needs a
 * server: the config gate, and the choosing between the several kinds of pack a real set
 * publishes - which is the only place a set could end up opening the wrong product.
 */
public final class PackOpeningGameTest {

    @GameTest(template = "empty")
    public static void noPackOpensOnAPlayOnlyServer(GameTestHelper helper) {
        TestConfig.with(helper, "[modes]\ncollection_enabled = false\n", () -> {
            String refusal = PackOpening.whyNot();
            if (refusal == null) {
                return "A server with collection off was willing to open a booster";
            }
            if (!"message.gathering.pack_collection_off".equals(refusal)) {
                return "The refusal was " + refusal;
            }
            return null;
        });
    }

    @GameTest(template = "empty")
    public static void packsOpenOnceCollectionIsOn(GameTestHelper helper) {
        TestConfig.with(helper, "[modes]\ncollection_enabled = true\n", () -> {
            String refusal = PackOpening.whyNot();
            return refusal == null ? null : "Collection was on and a booster was still refused: "
                    + refusal;
        });
    }

    @GameTest(template = "empty")
    public static void theKindAskedForIsTheKindOpened(GameTestHelper helper) {
        TestConfig.with(helper, "[modes]\ncollection_enabled = true\n", () -> {
            MtgjsonCollation.Reading reading = reading("draft", "collector");
            BoosterConfig chosen = PackOpening.pick(reading, "collector");
            return "tst:collector".equals(chosen == null ? null : chosen.id())
                    ? null
                    : "Asked for a collector pack and got " + (chosen == null ? "none" : chosen.id());
        });
    }

    @GameTest(template = "empty")
    public static void theServersOwnBoosterModelWinsWhenNobodySaid(GameTestHelper helper) {
        TestConfig.with(helper, """
                [modes]
                collection_enabled = true
                [collection]
                booster_model = "collector"
                """, () -> {
            BoosterConfig chosen = PackOpening.pick(reading("draft", "collector"), "");
            return "tst:collector".equals(chosen == null ? null : chosen.id())
                    ? null
                    : "The configured booster model was ignored: "
                            + (chosen == null ? "none" : chosen.id());
        });
    }

    @GameTest(template = "empty")
    public static void aSetWithoutTheUsualPacksStillOpensSomething(GameTestHelper helper) {
        TestConfig.with(helper, "[modes]\ncollection_enabled = true\n", () -> {
            // No play, draft or set booster anywhere - a real thing for older and stranger
            // products, and the case where a chain of preferences quietly gives up.
            BoosterConfig chosen = PackOpening.pick(reading("jumpstart"), "");
            if (chosen == null) {
                return "A set that publishes only a jumpstart pack opened nothing at all";
            }
            if (!"tst:jumpstart".equals(chosen.id())) {
                return "Opened " + chosen.id() + " from a set that only has a jumpstart pack";
            }
            return null;
        });
    }

    @GameTest(template = "empty")
    public static void aSetWithNoCollationOpensNothing(GameTestHelper helper) {
        TestConfig.with(helper, "[modes]\ncollection_enabled = true\n", () -> {
            MtgjsonCollation.Reading nothing =
                    new MtgjsonCollation.Reading("tst", Map.of(), List.of(), List.of());
            return PackOpening.pick(nothing, "") == null
                    ? null
                    : "A set with no collation still produced a pack";
        });
    }

    @GameTest(template = "empty")
    public static void everyCardTheOpenerNamedIsHandedOver(GameTestHelper helper) {
        UUID first = UUID.nameUUIDFromBytes("first".getBytes(StandardCharsets.UTF_8));
        UUID second = UUID.nameUUIDFromBytes("second".getBytes(StandardCharsets.UTF_8));
        OpenedPack pack = new OpenedPack("tst:draft", List.of(
                CardIdentity.ofPrinting(first, false),
                CardIdentity.ofPrinting(first, false),
                CardIdentity.ofPrinting(second, true)));

        PackOpening.Delivery delivery =
                PackOpening.whatToGive(pack, List.of(metadata(first), metadata(second)));

        if (delivery.unnameable() != 0) {
            helper.fail(delivery.unnameable() + " cards went missing from a pack nothing was "
                    + "wrong with");
            return;
        }
        if (delivery.giving().size() != 3) {
            helper.fail("A three-card pack handed over " + delivery.giving().size());
            return;
        }
        // The same printing twice is two cards, and the foil is still the foil.
        if (!delivery.giving().get(0).equals(delivery.giving().get(1))) {
            helper.fail("A pack with the same card twice handed over two different ones");
            return;
        }
        if (!delivery.giving().get(2).foil()) {
            helper.fail("A foil came out of the pack without being foil");
            return;
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aCardNothingCanNameIsLeftOutAndCounted(GameTestHelper helper) {
        UUID known = UUID.nameUUIDFromBytes("known".getBytes(StandardCharsets.UTF_8));
        UUID nameless = UUID.nameUUIDFromBytes("nameless".getBytes(StandardCharsets.UTF_8));
        OpenedPack pack = new OpenedPack("tst:draft", List.of(
                CardIdentity.ofPrinting(known, false),
                CardIdentity.ofPrinting(nameless, false)));

        PackOpening.Delivery delivery = PackOpening.whatToGive(pack, List.of(metadata(known)));

        if (delivery.giving().size() != 1 || delivery.unnameable() != 1) {
            helper.fail("A pack with one unlookupable card handed over " + delivery.giving().size()
                    + " and counted " + delivery.unnameable() + " missing");
            return;
        }
        if (!delivery.giving().get(0).scryfallId().equals(known)) {
            helper.fail("The card handed over was not the one that could be named");
            return;
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void askingForAKindASetDoesNotHaveSaysSoRatherThanBlamingTheSet(
            GameTestHelper helper) {
        MtgjsonCollation.Reading has = reading("draft");
        MtgjsonCollation.Reading hasNothing =
                new MtgjsonCollation.Reading("tst", Map.of(), List.of(), List.of());

        String wrongKind = PackOpening.whyNothingOpened(has, "collector");
        if (!"message.gathering.pack_no_such_kind".equals(wrongKind)) {
            helper.fail("Asking a set with boosters for a kind it lacks said " + wrongKind);
            return;
        }
        String noBoosters = PackOpening.whyNothingOpened(hasNothing, "collector");
        if (!"message.gathering.pack_no_collation".equals(noBoosters)) {
            helper.fail("A set with no boosters at all said " + noBoosters);
            return;
        }
        // Nobody named a kind, so there is no kind to blame.
        if (!"message.gathering.pack_no_collation".equals(PackOpening.whyNothingOpened(has, ""))) {
            helper.fail("Naming no kind still blamed the kind");
            return;
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------- bits

    /**
     * The card that remembers being opened is the best one in the pack.
     * <p>The comparison ran the wrong way: it started at the largest possible rank and kept
     * whatever came in below it, so the story went on the lowest-rarity card the pack
     * produced - the opposite of the ceremony's own glow, which rings the rarest.
     */
    @GameTest(template = "empty")
    public static void theStoryGoesToTheRarestCard(GameTestHelper helper) {
        UUID common = UUID.randomUUID();
        UUID rare = UUID.randomUUID();
        UUID mythic = UUID.randomUUID();
        List<CardIdentity> giving = List.of(
                CardIdentity.ofPrinting(common, false),
                CardIdentity.ofPrinting(mythic, false),
                CardIdentity.ofPrinting(rare, false));

        CardIdentity best = PackOpening.bestOf(giving, List.of(
                metadata(common, Rarity.COMMON),
                metadata(mythic, Rarity.MYTHIC),
                metadata(rare, Rarity.RARE)));

        if (best == null || !best.printing().filter(mythic::equals).isPresent()) {
            helper.fail("The pack's story went to " + best + " rather than to its mythic");
            return;
        }
        helper.succeed();
    }

    /**
     * A pack opened at once says which of its cards were worth opening it for: what is on the wants list
     * first, then the rares and better, best first, and never more than three.
     */
    @GameTest(template = "empty")
    public static void openingAtOnceNamesTheGoodCards(GameTestHelper helper) {
        UUID wanted = UUID.randomUUID();
        UUID rare = UUID.randomUUID();
        UUID mythic = UUID.randomUUID();
        UUID common = UUID.randomUUID();
        List<CardIdentity> giving = List.of(
                CardIdentity.ofPrinting(common, false),
                CardIdentity.ofPrinting(rare, true),
                CardIdentity.ofPrinting(wanted, false),
                CardIdentity.ofPrinting(mythic, false),
                CardIdentity.ofPrinting(rare, false));
        List<CardMetadata> about = List.of(
                named(common, "A Common", Rarity.COMMON),
                named(rare, "A Rare", Rarity.RARE),
                named(wanted, "A Wanted Common", Rarity.COMMON),
                named(mythic, "A Mythic", Rarity.MYTHIC));

        List<String> said = PackOpening.worthNaming(giving, about,
                dev.gathering.core.collection.WantsList.EMPTY.with(wanted)).stream()
                .map(net.minecraft.network.chat.Component::getString).toList();
        if (!said.equals(List.of("A Wanted Common", "A Mythic", "A Rare \u2726"))) {
            helper.fail("A pack opened at once named " + said);
            return;
        }
        List<net.minecraft.network.chat.Component> plain = PackOpening.worthNaming(
                List.of(CardIdentity.ofPrinting(common, false)), about,
                dev.gathering.core.collection.WantsList.EMPTY);
        if (!plain.isEmpty()) {
            helper.fail("A pack with nothing in it named " + plain);
            return;
        }
        helper.succeed();
    }

    private static CardMetadata named(UUID id, String name, Rarity rarity) {
        return new CardMetadata(
                id, id, name, "{1}", 1.0, "Artifact", "",
                java.util.Set.of(), java.util.Set.of(), List.of(), "normal",
                "tst", "Test Set", "1", rarity,
                false, true, true, false, false, List.of("paper"),
                Map.of(), Map.of(), "https://scryfall.com/card/tst/1");
    }

    private static CardMetadata metadata(UUID id) {
        return metadata(id, Rarity.COMMON);
    }

    private static CardMetadata metadata(UUID id, Rarity rarity) {
        return new CardMetadata(
                id, id, "Something", "{1}", 1.0, "Artifact", "",
                java.util.Set.of(), java.util.Set.of(), List.of(), "normal",
                "tst", "Test Set", "1", rarity,
                false, true, true, false, false, List.of("paper"),
                Map.of(), Map.of(), "https://scryfall.com/card/tst/1");
    }


    private static MtgjsonCollation.Reading reading(String... kinds) {
        Map<String, BoosterConfig> packs = new LinkedHashMap<>();
        for (String kind : kinds) {
            packs.put(kind, config(kind));
        }
        return new MtgjsonCollation.Reading("tst", packs, List.of(), List.of());
    }

    private static BoosterConfig config(String kind) {
        Map<String, BoosterSheet> sheets = new LinkedHashMap<>();
        sheets.put("common", new BoosterSheet("common", false, false, false,
                Map.of(UUID.nameUUIDFromBytes(kind.getBytes(StandardCharsets.UTF_8)), 1L)));
        return new BoosterConfig("tst", kind, sheets,
                List.of(new BoosterVariant("plain", 1, Map.of("common", 1))));
    }

}
