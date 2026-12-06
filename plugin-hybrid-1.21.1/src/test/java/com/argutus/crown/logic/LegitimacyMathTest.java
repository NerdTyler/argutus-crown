package com.argutus.crown.logic;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LegitimacyMathTest {

    private static LegitimacyMath.Event ev(double delta, long day) {
        return new LegitimacyMath.Event(delta, day);
    }

    @Test void emptyLedgerYieldsExactlyBase() {
        // The no-grind invariant's floor: with no recorded events there is
        // nothing to derive — the score IS the base, untouched.
        assertEquals(50.0, LegitimacyMath.derive(50, List.of(), 100, 30, 0, 100), 0.0001);
        assertEquals(50.0, LegitimacyMath.derive(50, null, 100, 30, 0, 100), 0.0001);
    }

    @Test void deriveIsPure() {
        // Same inputs -> same output, every time: derivation, not storage.
        List<LegitimacyMath.Event> ledger = List.of(ev(20, 90), ev(-12, 40), ev(5, 100));
        double first = LegitimacyMath.derive(50, ledger, 100, 30, 0, 100);
        double second = LegitimacyMath.derive(50, ledger, 100, 30, 0, 100);
        assertEquals(first, second, 0.0000001);
        // And the ledger itself is not mutated by being read.
        assertEquals(3, ledger.size());
    }

    @Test void freshEventsCountAtFullWeight() {
        // An event today (age 0) decays by 0.5^0 = 1.
        assertEquals(70.0, LegitimacyMath.derive(50, List.of(ev(20, 100)), 100, 30, 0, 100), 0.001);
        assertEquals(30.0, LegitimacyMath.derive(50, List.of(ev(-20, 100)), 100, 30, 0, 100), 0.001);
    }

    @Test void decayHalvesEachHalfLife() {
        // +40 recorded exactly one half-life (30d) ago counts +20; two half-lives ago, +10.
        assertEquals(70.0, LegitimacyMath.derive(50, List.of(ev(40, 70)), 100, 30, 0, 100), 0.001);
        assertEquals(60.0, LegitimacyMath.derive(50, List.of(ev(40, 40)), 100, 30, 0, 100), 0.001);
        // Old sins fade too: -40 from two half-lives ago only costs 10.
        assertEquals(40.0, LegitimacyMath.derive(50, List.of(ev(-40, 40)), 100, 30, 0, 100), 0.001);
    }

    @Test void futureEventsAreExcluded() {
        // The ledger cannot pre-pay legitimacy: tomorrow's triumph counts for nothing today.
        assertEquals(50.0, LegitimacyMath.derive(50, List.of(ev(90, 101)), 100, 30, 0, 100), 0.001);
        assertEquals(60.0, LegitimacyMath.derive(50, List.of(ev(90, 101), ev(10, 100)), 100, 30, 0, 100), 0.001);
    }

    @Test void nonPositiveHalfLifeDisablesDecay() {
        assertEquals(90.0, LegitimacyMath.derive(50, List.of(ev(40, 1)), 1000, 0, 0, 100), 0.001);
        assertEquals(90.0, LegitimacyMath.derive(50, List.of(ev(40, 1)), 1000, -5, 0, 100), 0.001);
    }

    @Test void derivationClampsToMinMax() {
        assertEquals(100.0, LegitimacyMath.derive(50, List.of(ev(500, 100)), 100, 30, 0, 100), 0.001);
        assertEquals(0.0, LegitimacyMath.derive(50, List.of(ev(-500, 100)), 100, 30, 0, 100), 0.001);
        // A narrower configured band clamps to the band, not the scale.
        assertEquals(90.0, LegitimacyMath.derive(50, List.of(ev(500, 100)), 100, 30, 10, 90), 0.001);
        assertEquals(10.0, LegitimacyMath.derive(50, List.of(ev(-500, 100)), 100, 30, 10, 90), 0.001);
    }

    @Test void mixedLedgerSumsDecayedDeltas() {
        // base 50 + 20 (today) + 20 decayed to 10 (one half-life) - 10 decayed to 5 (one half-life) = 75
        List<LegitimacyMath.Event> ledger = List.of(ev(20, 100), ev(20, 70), ev(-10, 70));
        assertEquals(75.0, LegitimacyMath.derive(50, ledger, 100, 30, 0, 100), 0.001);
    }

    @Test void bands() {
        assertEquals("CRISIS", LegitimacyMath.band(0));
        assertEquals("CRISIS", LegitimacyMath.band(24.9));
        assertEquals("SHAKY", LegitimacyMath.band(25));
        assertEquals("SHAKY", LegitimacyMath.band(44.9));
        assertEquals("STABLE", LegitimacyMath.band(45));
        assertEquals("STABLE", LegitimacyMath.band(64.9));
        assertEquals("STRONG", LegitimacyMath.band(65));
        assertEquals("STRONG", LegitimacyMath.band(84.9));
        assertEquals("REVERED", LegitimacyMath.band(85));
        assertEquals("REVERED", LegitimacyMath.band(100));
    }
}
