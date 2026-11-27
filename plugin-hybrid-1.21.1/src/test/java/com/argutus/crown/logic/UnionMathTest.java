package com.argutus.crown.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UnionMathTest {

    // One generation = 365 days; integration legitimacy floor = 60.
    @Test void integrationUnlockBoundaries() {
        assertTrue(UnionMath.integrationUnlocked(365, 365, 60, 60, 60));   // exactly a generation, both at floor
        assertTrue(UnionMath.integrationUnlocked(500, 365, 90, 75, 60));
        assertFalse(UnionMath.integrationUnlocked(364, 365, 90, 90, 60));  // a day short of a generation
        assertFalse(UnionMath.integrationUnlocked(365, 365, 59.9, 90, 60)); // senior below the floor
        assertFalse(UnionMath.integrationUnlocked(365, 365, 90, 59.9, 60)); // junior below the floor
        assertFalse(UnionMath.integrationUnlocked(0, 365, 100, 100, 60));   // brand-new union, however loved
    }

    @Test void strainAccumulatesFromViolationsAndRetests() {
        assertEquals(10.0, UnionMath.strainAfter(10, false, false, false, 15, 5), 0.001); // quiet period: no change
        assertEquals(25.0, UnionMath.strainAfter(10, true, false, false, 15, 5), 0.001);  // constitution violated
        assertEquals(15.0, UnionMath.strainAfter(10, false, true, false, 15, 5), 0.001);  // succession re-test survived
        assertEquals(30.0, UnionMath.strainAfter(10, true, true, false, 15, 5), 0.001);   // both
    }

    @Test void strainClampsToScale() {
        assertEquals(100.0, UnionMath.strainAfter(95, true, true, false, 15, 5), 0.001);
        assertEquals(0.0, UnionMath.strainAfter(0, false, false, false, -15, -5), 0.001); // negative weights can't go below 0
    }

    @Test void sovereignChangedEndsTheUnion() {
        // The -1 sentinel: the union ends by inheritance, it does not strain.
        assertEquals(-1.0, UnionMath.strainAfter(10, false, false, true, 15, 5), 0.001);
        assertEquals(-1.0, UnionMath.strainAfter(80, true, true, true, 15, 5), 0.001); // even mid-crisis
        assertEquals(UnionMath.UNION_ENDED, UnionMath.strainAfter(0, false, false, true, 0, 0), 0.001);
    }
}
