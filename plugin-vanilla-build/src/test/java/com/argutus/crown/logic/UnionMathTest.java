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

    // ---- 1.1.0 runtime rules ----

    @Test void unionSubjectsAreExemptFromStandardObligations() {
        // HARD INVARIANT (§C11): no tribute schedule, no liberty desire,
        // no protection duty, no integration for union partners — ever.
        assertTrue(UnionMath.exemptFromSubjectObligations("UNION"));
        assertFalse(UnionMath.exemptFromSubjectObligations("VASSAL"));
        assertFalse(UnionMath.exemptFromSubjectObligations("TRIBUTARY"));
        assertFalse(UnionMath.exemptFromSubjectObligations("PUPPET"));
        assertFalse(UnionMath.exemptFromSubjectObligations(null));
        assertFalse(UnionMath.exemptFromSubjectObligations("union")); // exact type token only
    }

    @Test void onlyDecreeAmendmentsStrainTheUnion() {
        // The sovereign ruling the junior by fiat strains the union;
        // the junior amending its own charter by its own rules does not.
        assertTrue(UnionMath.isDecreeVia("CROWN_DECREE"));
        assertTrue(UnionMath.isDecreeVia("LEADER_DECREE"));
        assertFalse(UnionMath.isDecreeVia("SUPERMAJORITY_DELAY"));
        assertFalse(UnionMath.isDecreeVia("ASSEMBLY_SUPERMAJORITY"));
        assertFalse(UnionMath.isDecreeVia("COUNCIL_SCORE"));
        assertFalse(UnionMath.isDecreeVia("TENET_BOUND"));
        assertFalse(UnionMath.isDecreeVia("CUSTOM"));
        assertFalse(UnionMath.isDecreeVia(null));
    }

    @Test void dissolutionNeedsSustainedStrain() {
        assertTrue(UnionMath.dissolutionDue(60, 3, 60, 3));   // at the line, sustained
        assertTrue(UnionMath.dissolutionDue(90, 10, 60, 3));
        assertFalse(UnionMath.dissolutionDue(60, 2, 60, 3));  // one bad stretch is not enough
        assertFalse(UnionMath.dissolutionDue(59.9, 30, 60, 3)); // below the line never dissolves
        assertFalse(UnionMath.dissolutionDue(100, 0, 60, 3));
    }

    @Test void contestedPartingLine() {
        assertTrue(UnionMath.contested(40, 40));
        assertTrue(UnionMath.contested(85, 40));
        assertFalse(UnionMath.contested(39.9, 40));
        assertFalse(UnionMath.contested(0, 40));
    }

    @Test void sovereignChangedEndsTheUnion() {
        // The -1 sentinel: the union ends by inheritance, it does not strain.
        assertEquals(-1.0, UnionMath.strainAfter(10, false, false, true, 15, 5), 0.001);
        assertEquals(-1.0, UnionMath.strainAfter(80, true, true, true, 15, 5), 0.001); // even mid-crisis
        assertEquals(UnionMath.UNION_ENDED, UnionMath.strainAfter(0, false, false, true, 0, 0), 0.001);
    }
}
