package com.argutus.crown.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CoreMathTest {

    // Config used across the tests: 365 days held, 60% demographic share.
    private static final long CORE_DAYS = 365;
    private static final double CORE_SHARE = 0.6;

    @Test void coreAtBothBoundaries() {
        assertTrue(CoreMath.isCore(365, 0.6, CORE_DAYS, CORE_SHARE));   // exactly on both lines
        assertTrue(CoreMath.isCore(400, 0.9, CORE_DAYS, CORE_SHARE));   // comfortably past both
    }

    @Test void notCoreWhenEitherLegFallsShort() {
        assertFalse(CoreMath.isCore(364, 0.9, CORE_DAYS, CORE_SHARE));  // one day short
        assertFalse(CoreMath.isCore(365, 0.59, CORE_DAYS, CORE_SHARE)); // share just under
        assertFalse(CoreMath.isCore(0, 0.0, CORE_DAYS, CORE_SHARE));    // brand-new claim
        assertFalse(CoreMath.isCore(1000, 0.1, CORE_DAYS, CORE_SHARE)); // held forever, wrong people
    }

    @Test void progressIsTheWeakerLeg() {
        // Half the time, full share: progress is the time leg.
        assertEquals(0.5, CoreMath.coreProgress(182, 0.6, 364, CORE_SHARE), 0.001);
        // Full time, half the share: progress is the share leg.
        assertEquals(0.5, CoreMath.coreProgress(365, 0.3, CORE_DAYS, CORE_SHARE), 0.001);
        // Both legs at 3/4.
        assertEquals(0.75, CoreMath.coreProgress(273, 0.45, 364, CORE_SHARE), 0.001);
    }

    @Test void progressClampsToUnitInterval() {
        assertEquals(1.0, CoreMath.coreProgress(3650, 1.0, CORE_DAYS, CORE_SHARE), 0.001); // way past both
        assertEquals(0.0, CoreMath.coreProgress(0, 0.0, CORE_DAYS, CORE_SHARE), 0.001);
        assertEquals(0.0, CoreMath.coreProgress(-10, -0.5, CORE_DAYS, CORE_SHARE), 0.001);  // negatives floor at 0
    }

    @Test void progressReachesOneExactlyWhenCore() {
        assertEquals(1.0, CoreMath.coreProgress(365, 0.6, CORE_DAYS, CORE_SHARE), 0.001);
        assertTrue(CoreMath.coreProgress(364, 0.6, CORE_DAYS, CORE_SHARE) < 1.0);
    }

    @Test void zeroThresholdsCountAsSatisfied() {
        assertEquals(1.0, CoreMath.coreProgress(0, 0.0, 0, 0.0), 0.001);
        assertTrue(CoreMath.isCore(0, 0.0, 0, 0.0));
    }
}
