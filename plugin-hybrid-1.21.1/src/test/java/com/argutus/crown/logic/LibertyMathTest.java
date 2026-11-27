package com.argutus.crown.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LibertyMathTest {

    // Equal weights for the monotonicity tests.
    private static double desire(double subj, double over, double legit, double burden, double kinship) {
        return LibertyMath.desire(subj, over, legit, burden, kinship, 0.25, 0.25, 0.25, 0.25);
    }

    @Test void strongerSubjectDesiresMore() {
        double weak = desire(10, 100, 50, 0.3, 0.5);
        double even = desire(50, 100, 50, 0.3, 0.5);
        double peer = desire(100, 100, 50, 0.3, 0.5);
        assertTrue(weak < even && even < peer, "desire must rise with relative strength");
    }

    @Test void legitimateOverlordDesiresLess() {
        double revered = desire(50, 100, 100, 0.3, 0.5);
        double middling = desire(50, 100, 50, 0.3, 0.5);
        double failed = desire(50, 100, 0, 0.3, 0.5);
        assertTrue(revered < middling && middling < failed, "desire must fall as overlord legitimacy rises");
    }

    @Test void heavierBurdenAndStrangerKinshipRaiseDesire() {
        double light = desire(50, 100, 50, 0.0, 0.5);
        double heavy = desire(50, 100, 50, 1.0, 0.5);
        assertTrue(heavy > light);
        double kin = desire(50, 100, 50, 0.3, 1.0);
        double stranger = desire(50, 100, 50, 0.3, 0.0);
        assertTrue(stranger > kin);
    }

    @Test void extremesHitTheScaleEnds() {
        // Weak, revered overlord, no tribute, full kinship: no desire at all.
        assertEquals(0.0, LibertyMath.desire(0, 100, 100, 0, 1, 0.25, 0.25, 0.25, 0.25), 0.001);
        // Overwhelming subject, illegitimate overlord, crushing tribute, no kinship: full desire.
        assertEquals(100.0, LibertyMath.desire(300, 100, 0, 1, 0, 0.25, 0.25, 0.25, 0.25), 0.001);
    }

    @Test void strengthSaturatesAtOneAndAHalfTimes() {
        // Past 1.5x the overlord's strength, more strength adds nothing.
        double at150 = desire(150, 100, 50, 0.3, 0.5);
        double at300 = desire(300, 100, 50, 0.3, 0.5);
        assertEquals(at150, at300, 0.001);
    }

    @Test void weightsAreNormalized() {
        // Doubling every weight must not change the result.
        double a = LibertyMath.desire(50, 100, 50, 0.4, 0.2, 1, 2, 1, 2);
        double b = LibertyMath.desire(50, 100, 50, 0.4, 0.2, 2, 4, 2, 4);
        assertEquals(a, b, 0.001);
        // A single live weight isolates its factor: strength only, parity = 2/3 of scale.
        assertEquals(100.0 * (2.0 / 3.0), LibertyMath.desire(100, 100, 0, 1, 0, 1, 0, 0, 0), 0.001);
    }

    @Test void zeroWeightsYieldZeroDesire() {
        assertEquals(0.0, LibertyMath.desire(300, 100, 0, 1, 0, 0, 0, 0, 0), 0.001);
    }

    @Test void outOfRangeInputsClamp() {
        // Burden/kinship outside 0..1 and legitimacy outside 0..100 cannot escape the scale.
        double v = LibertyMath.desire(50, 100, 250, 7, -3, 0.25, 0.25, 0.25, 0.25);
        assertTrue(v >= 0 && v <= 100);
        assertEquals(desire(50, 100, 100, 1, 0), v, 0.001);
        // A zero-strength overlord is floored to 1, not a division by zero.
        assertTrue(LibertyMath.desire(50, 0, 50, 0.3, 0.5, 0.25, 0.25, 0.25, 0.25) > 0);
    }
}
