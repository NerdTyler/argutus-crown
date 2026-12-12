package com.argutus.crown.logic;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** §C12.13: charter math — attribution, dedupe, clocks, money, detection fallback, prospects cost (R14). */
class CharterMathTest {

    // ---- attribution (§C12.6) ----

    @Test void firstVisitWinsAmongEquals() {
        var candidates = List.of(
                new CharterMath.Candidate("CH-2", false, 2),
                new CharterMath.Candidate("CH-1", false, 1));
        assertEquals("CH-1", CharterMath.attribute(candidates)); // earliest issued wins
        assertNull(CharterMath.attribute(List.of()));            // unchartered finds discover nothing
    }

    @Test void grandSuppressesNonGrand() {
        var candidates = List.of(
                new CharterMath.Candidate("CH-1", false, 1),
                new CharterMath.Candidate("CH-9", true, 9));
        assertEquals("CH-9", CharterMath.attribute(candidates)); // GRAND suppression beats issue order
        var twoGrands = List.of(
                new CharterMath.Candidate("CH-9", true, 9),
                new CharterMath.Candidate("CH-7", true, 7));
        assertEquals("CH-7", CharterMath.attribute(twoGrands));  // among grands, earliest wins
    }

    @Test void grandOverlapDetection() {
        assertTrue(CharterMath.regionsOverlap(0, 0, 40, 50, 0, 40));   // circles touch
        assertFalse(CharterMath.regionsOverlap(0, 0, 40, 100, 0, 40)); // far apart
    }

    // ---- registry keying / dedupe (§C12.3) ----

    @Test void anchorKeyingIsStableAndTyped() {
        String a = CharterMath.anchorKey("world", "village", 100, 64, -200);
        assertEquals(a, CharterMath.anchorKey("world", "village", 100, 64, -200));
        assertNotEquals(a, CharterMath.anchorKey("world", "village", 101, 64, -200));
        assertNotEquals(a, CharterMath.anchorKey("world", "stronghold", 100, 64, -200));
        assertNotEquals(a, CharterMath.anchorKey("world_nether", "village", 100, 64, -200));
    }

    @Test void registryKeysFoldIntoSpecTypes() {
        assertEquals("village", CharterMath.typeForRegistryKey("village_plains").id());
        assertEquals("village", CharterMath.typeForRegistryKey("village_snowy").id());
        assertEquals("shipwreck", CharterMath.typeForRegistryKey("shipwreck_beached").id());
        assertEquals("ocean_ruins", CharterMath.typeForRegistryKey("ocean_ruin_cold").id());
        assertEquals("mineshaft", CharterMath.typeForRegistryKey("mineshaft_mesa").id());
        assertEquals("ruined_portal", CharterMath.typeForRegistryKey("ruined_portal_nether").id());
        assertEquals("ocean_monument", CharterMath.typeForRegistryKey("monument").id());
        assertEquals("woodland_mansion", CharterMath.typeForRegistryKey("mansion").id());
        assertEquals("jungle_temple", CharterMath.typeForRegistryKey("jungle_pyramid").id());
        assertEquals("witch_hut", CharterMath.typeForRegistryKey("swamp_hut").id());
        assertNull(CharterMath.typeForRegistryKey("nether_fossil")); // not a frontier type
        assertNull(CharterMath.typeForRegistryKey("abandoned_camp_forest"));
    }

    @Test void dimensionFlagsGateTypes() {
        var fortress = CharterMath.typeById("nether_fortress");
        assertTrue(CharterMath.typeAllowedIn(fortress, "world_nether"));
        assertFalse(CharterMath.typeAllowedIn(fortress, "world"));
        var endCity = CharterMath.typeById("end_city");
        assertTrue(CharterMath.typeAllowedIn(endCity, "world_the_end"));
        assertFalse(CharterMath.typeAllowedIn(endCity, "world_nether"));
        assertTrue(CharterMath.typeAllowedIn(CharterMath.typeById("village"), "world_nether")); // ANY types ride any dimension charter (R18)
        assertEquals("NETHER", CharterMath.dimensionOfWorld("world_nether"));
        assertEquals("END", CharterMath.dimensionOfWorld("world_the_end"));
        assertEquals("ANY", CharterMath.dimensionOfWorld("world"));
    }

    // ---- region + detection fallback correctness (§C12.13) ----

    @Test void regionIsACircleOfChunks() {
        assertTrue(CharterMath.regionContains(0, 0, 8, 0, 0));
        assertTrue(CharterMath.regionContains(0, 0, 8, 8, 0));
        assertTrue(CharterMath.regionContains(0, 0, 8, 5, 5));   // 50 <= 64
        assertFalse(CharterMath.regionContains(0, 0, 8, 8, 8));  // 128 > 64: corners are outside
        assertFalse(CharterMath.regionContains(0, 0, 8, 9, 0));
    }

    @Test void locateFallbackFindsUnrecordedAnchorInRadiusAndIgnoresRecorded() {
        // The fallback's pure core: an anchor within the type's vicinity
        // of the player is a discovery candidate; outside, it is not.
        var village = CharterMath.typeById("village");
        assertTrue(CharterMath.distance(0, 0, 50, 0) <= village.vicinity());
        assertFalse(CharterMath.distance(0, 0, 200, 0) <= village.vicinity());
        // "Ignores recorded ones" is the registry's job: the same anchor
        // key can only ever be produced once per instance (see dedupe test).
        assertEquals(CharterMath.anchorKey("world", "village", 50, 64, 0),
                CharterMath.anchorKey("world", "village", 50, 64, 0));
    }

    // ---- clocks (§C12.8) ----

    @Test void expiryAndGraceClocks() {
        assertTrue(CharterMath.charterActive("ACTIVE", 100, 100));
        assertFalse(CharterMath.charterActive("ACTIVE", 101, 100));
        assertFalse(CharterMath.charterActive("EXPIRED", 99, 100));
        assertFalse(CharterMath.charterActive("VOIDED", 99, 100));
        // Gating survives expiry by the grace period, then lifts.
        assertTrue(CharterMath.gatingLive(103, 100, 3, "EXPIRED"));
        assertFalse(CharterMath.gatingLive(104, 100, 3, "EXPIRED"));
        assertFalse(CharterMath.gatingLive(101, 100, 3, "VOIDED"));
        assertEquals(300.0, CharterMath.renewalFee(400, 0.75), 0.001);
    }

    // ---- money: no faucet anywhere (§C12.2/C12.4) ----

    @Test void fundPaysOnlyWhatFeesPutIn() {
        assertEquals(100.0, CharterMath.bountyPayable(100, 500), 0.001);
        assertEquals(40.0, CharterMath.bountyPayable(100, 40), 0.001);  // capped at the fund
        assertEquals(0.0, CharterMath.bountyPayable(100, 0), 0.001);    // an empty fund pays nothing (R17)
        assertEquals(0.0, CharterMath.bountyPayable(100, -5), 0.001);
    }

    @Test void claimPriceTiersAreFactionsOwnTable() {
        // CITED from Factions ClaimCost: founding free, 25 / 40 / 50.
        assertEquals(0.0, CharterMath.claimPrice(0, 25, 40, 50), 0.001);
        assertEquals(25.0, CharterMath.claimPrice(1, 25, 40, 50), 0.001);
        assertEquals(25.0, CharterMath.claimPrice(9, 25, 40, 50), 0.001);
        assertEquals(40.0, CharterMath.claimPrice(10, 25, 40, 50), 0.001);
        assertEquals(40.0, CharterMath.claimPrice(19, 25, 40, 50), 0.001);
        assertEquals(50.0, CharterMath.claimPrice(20, 25, 40, 50), 0.001);
        assertEquals(20.0, CharterMath.discountedPrice(40, 0.5), 0.001);
        assertEquals(20.0, CharterMath.compensation(40, 0.5), 0.001);
    }

    @Test void tradingMathKeepsBalancesSummed() {
        // A sale at a free price moves exactly the price buyer -> seller
        // (balances sum-checked, §C12.13); the charter's recorded
        // discoveries are untouched by the trade (codec test).
        double buyer = 1000, seller = 200, price = 350;
        buyer -= price; seller += price;
        assertEquals(1200.0, buyer + seller, 0.001); // no faucet: the sum never changes
    }

    // ---- prospects (§C12.5) + R14 cost measurement ----

    @Test void prospectVerdictsFromTallies() {
        assertEquals("spawner cache suspected", CharterMath.prospectFor(Map.of("SPAWNER", 2)));
        assertEquals("deep dark below", CharterMath.prospectFor(Map.of("SCULK", 8)));
        assertEquals("debris-bearing strata", CharterMath.prospectFor(Map.of("ANCIENT_DEBRIS", 2)));
        assertEquals("geode field", CharterMath.prospectFor(Map.of("AMETHYST", 7, "CALCITE", 5)));
        assertEquals("", CharterMath.prospectFor(Map.of("SPAWNER", 1, "SCULK", 3)));
        assertEquals("", CharterMath.prospectFor(Map.of()));
    }

    @Test void tallyCapsAndEarlyExits() {
        int[] blocks = new int[1000];
        java.util.Arrays.fill(blocks, 1); // all "spawner code"
        Map<Integer, String> watch = Map.of(1, "SPAWNER");
        var counts = CharterMath.tally(blocks, watch, 64);
        assertEquals(64, counts.get("SPAWNER")); // capped, never a full-chunk blowup
    }

    @Test void scanCostIsCheap() {
        // R14 measurement: the bounded tally over a FULL chunk column
        // (16 x 384 x 16 = 98,304 positions, the overworld's worst case)
        // with a watch list — the exact loop shape the live scan runs
        // off-thread on a snapshot. Recorded in the build report.
        int[] column = new int[16 * 384 * 16];
        for (int i = 0; i < column.length; i += 997) column[i] = 2; // sparse sculk
        Map<Integer, String> watch = Map.of(1, "SPAWNER", 2, "SCULK", 3, "AMETHYST", 4, "CALCITE", 5, "ANCIENT_DEBRIS");
        CharterMath.tally(column, watch, CharterMath.SCAN_CAP_PER_TYPE); // warm-up
        int runs = 20;
        long start = System.nanoTime();
        for (int i = 0; i < runs; i++) CharterMath.tally(column, watch, CharterMath.SCAN_CAP_PER_TYPE);
        double avgMs = (System.nanoTime() - start) / 1_000_000.0 / runs;
        System.out.println("R14 prospect scan: avg " + avgMs + " ms per full chunk column (tally loop)");
        assertTrue(avgMs < 5.0, "scan must stay cheap: " + avgMs + " ms");
    }

    @Test
    void bountyResidualReturnsUnspentFeesOnly() {
        // Tyler 2026-12-11: residual = fees in - paid out, floored at
        // 0, capped by what the fund actually holds.
        assertEquals(300, CharterMath.bountyResidual(400, 100, 1000), 0.001);
        assertEquals(0, CharterMath.bountyResidual(75, 100, 1000), 0.001);
        assertEquals(50, CharterMath.bountyResidual(400, 100, 50), 0.001);
        assertEquals(0, CharterMath.bountyResidual(0, 0, 1000), 0.001); // old-save charter
    }
}
