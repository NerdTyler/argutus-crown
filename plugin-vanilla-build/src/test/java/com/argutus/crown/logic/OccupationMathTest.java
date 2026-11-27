package com.argutus.crown.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OccupationMathTest {

    private static final double BASE = 1.0; // 1 settling point per day, unmodified

    @Test void settlingStallsAtWarAndUnderAtrocity() {
        assertEquals(0.0, OccupationMath.dailyDelta(0, false, 1, true, true, false, BASE), 0.001);
        assertEquals(0.0, OccupationMath.dailyDelta(0, false, 1, true, false, true, BASE), 0.001);
        assertEquals(0.0, OccupationMath.dailyDelta(0, true, 1, true, true, true, BASE), 0.001);
    }

    @Test void baselineDelta() {
        // No foreignness, no core, full co-share, no institutions: the raw base rate.
        assertEquals(1.0, OccupationMath.dailyDelta(0, false, 1, false, false, false, BASE), 0.001);
        // No co-population at all halves it.
        assertEquals(0.5, OccupationMath.dailyDelta(0, false, 0, false, false, false, BASE), 0.001);
    }

    @Test void coresSettleFaster() {
        double plain = OccupationMath.dailyDelta(0.3, false, 0.5, false, false, false, BASE);
        double core = OccupationMath.dailyDelta(0.3, true, 0.5, false, false, false, BASE);
        assertEquals(plain * 1.5, core, 0.001);
        assertTrue(core > plain);
    }

    @Test void foreignnessSlowsSettling() {
        double home = OccupationMath.dailyDelta(0, false, 0.5, false, false, false, BASE);
        double foreign = OccupationMath.dailyDelta(1, false, 0.5, false, false, false, BASE);
        assertEquals(home * 0.3, foreign, 0.001); // wholly foreign: 70% slower
        assertTrue(foreign > 0);                  // slower, never stalled by foreignness alone
    }

    @Test void institutionsAccelerate() {
        double without = OccupationMath.dailyDelta(0.2, false, 0.5, false, false, false, BASE);
        double with = OccupationMath.dailyDelta(0.2, false, 0.5, true, false, false, BASE);
        assertEquals(without * 1.35, with, 0.001);
    }

    @Test void deltaNeverNegative() {
        assertEquals(0.0, OccupationMath.dailyDelta(0, false, 1, false, false, false, -5), 0.001);
        // Out-of-range fractions clamp instead of inverting the curve.
        assertEquals(OccupationMath.dailyDelta(1, false, 1, false, false, false, BASE),
                OccupationMath.dailyDelta(9, false, 4, false, false, false, BASE), 0.001);
    }

    @Test void garrisonFallsAsSettlingRises() {
        double fresh = OccupationMath.garrisonRequired(0, 0.5, 10);
        double half = OccupationMath.garrisonRequired(50, 0.5, 10);
        double settled = OccupationMath.garrisonRequired(100, 0.5, 10);
        assertEquals(20.0, fresh, 0.001);   // 10 * (1 + 2*0.5) * 1
        assertEquals(10.0, half, 0.001);
        assertEquals(0.0, settled, 0.001);  // a settled claim needs no garrison
        assertTrue(fresh > half && half > settled);
    }

    @Test void garrisonScalesWithForeignness() {
        assertEquals(10.0, OccupationMath.garrisonRequired(0, 0, 10), 0.001);
        assertEquals(30.0, OccupationMath.garrisonRequired(0, 1, 10), 0.001); // wholly foreign: x3
        assertTrue(OccupationMath.garrisonRequired(0, 0.5, -10) == 0.0);      // never negative
    }

    @Test void taxFactorEndpointsAndMidpoint() {
        assertEquals(0.25, OccupationMath.taxFactor(0, 0.25), 0.001);   // unsettled: floor only
        assertEquals(1.0, OccupationMath.taxFactor(100, 0.25), 0.001);  // settled: full yield
        assertEquals(0.625, OccupationMath.taxFactor(50, 0.25), 0.001); // linear midpoint
        assertEquals(0.0, OccupationMath.taxFactor(0, 0.0), 0.001);     // zero floor, zero yield
    }
}
