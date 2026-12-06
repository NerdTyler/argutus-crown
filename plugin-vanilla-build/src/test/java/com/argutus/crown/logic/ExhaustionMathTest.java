package com.argutus.crown.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ExhaustionMathTest {

    @Test void accrualSumsAllTerms() {
        // 10 current + 2 base + 3 occupied claims * 1.5 + deficit 4 * 0.5 = 18.5
        assertEquals(18.5, ExhaustionMath.accrue(10, 2, 3, 1.5, 4, 0.5, 100), 0.001);
        // Quiet day: only the base rate lands.
        assertEquals(12.0, ExhaustionMath.accrue(10, 2, 0, 1.5, 0, 0.5, 100), 0.001);
    }

    @Test void accrualIgnoresScoreSurplus() {
        // A NEGATIVE deficit (winning) never reduces exhaustion.
        assertEquals(12.0, ExhaustionMath.accrue(10, 2, 0, 1.5, -8, 0.5, 100), 0.001);
    }

    @Test void accrualClampsToMaxAndZero() {
        assertEquals(100.0, ExhaustionMath.accrue(95, 10, 5, 2, 10, 1, 100), 0.001);
        assertEquals(80.0, ExhaustionMath.accrue(75, 10, 0, 0, 0, 0, 80), 0.001); // config max respected
        assertEquals(0.0, ExhaustionMath.accrue(0, -5, 0, 0, 0, 0, 100), 0.001);  // never below 0
    }

    @Test void recoveryDecreasesAndFloorsAtZero() {
        assertEquals(7.0, ExhaustionMath.recover(10, 3), 0.001);
        assertEquals(0.0, ExhaustionMath.recover(2, 5), 0.001);   // floor
        assertEquals(0.0, ExhaustionMath.recover(0, 5), 0.001);
        assertEquals(10.0, ExhaustionMath.recover(10, -3), 0.001); // "recovery" never raises the score
    }

    @Test void bandsFollowTheHalfHighRule() {
        // high = 60, extreme = 90: LOW < 30, MODERATE < 60, HIGH < 90, EXTREME >= 90.
        assertEquals("LOW", ExhaustionMath.band(0, 60, 90));
        assertEquals("LOW", ExhaustionMath.band(29.9, 60, 90));
        assertEquals("MODERATE", ExhaustionMath.band(30, 60, 90));
        assertEquals("MODERATE", ExhaustionMath.band(59.9, 60, 90));
        assertEquals("HIGH", ExhaustionMath.band(60, 60, 90));
        assertEquals("HIGH", ExhaustionMath.band(89.9, 60, 90));
        assertEquals("EXTREME", ExhaustionMath.band(90, 60, 90));
        assertEquals("EXTREME", ExhaustionMath.band(100, 60, 90));
    }

    @Test void foggedBandAlwaysContainsTheTrueValue() {
        for (double v : new double[]{0, 12.5, 50, 87.3, 100}) {
            double[] band = ExhaustionMath.foggedBand(v, 15);
            assertEquals(2, band.length);
            assertTrue(band[0] <= v && v <= band[1], "true value " + v + " outside fogged band");
            assertTrue(band[0] >= 0 && band[1] <= 100, "fogged band escapes the 0..100 scale");
        }
    }

    @Test void foggedBandWidthAndClamping() {
        double[] mid = ExhaustionMath.foggedBand(50, 15);
        assertEquals(35.0, mid[0], 0.001);
        assertEquals(65.0, mid[1], 0.001);
        double[] low = ExhaustionMath.foggedBand(5, 15);   // clamped at 0, not -10
        assertEquals(0.0, low[0], 0.001);
        assertEquals(20.0, low[1], 0.001);
        double[] high = ExhaustionMath.foggedBand(97, 15); // clamped at 100
        assertEquals(82.0, high[0], 0.001);
        assertEquals(100.0, high[1], 0.001);
        double[] exact = ExhaustionMath.foggedBand(50, 0); // perfect espionage: zero-width band
        assertEquals(50.0, exact[0], 0.001);
        assertEquals(50.0, exact[1], 0.001);
    }

    @Test void espionageFogNarrowsOnlyWhenItReports() {
        // §C3 1.1.0 consumer contract: a reported width >= 0 wins...
        assertEquals(5.0, ExhaustionMath.effectiveFogWidth(5, 15), 0.001);   // spies narrow the band
        assertEquals(0.0, ExhaustionMath.effectiveFogWidth(0, 15), 0.001);   // perfect access: exact read
        assertEquals(22.0, ExhaustionMath.effectiveFogWidth(22, 15), 0.001); // a reported width is used as reported
        // ...and any negative report (no data / API absent) falls back to
        // the config default EXACTLY as Crown 1.0.0 behaved.
        assertEquals(15.0, ExhaustionMath.effectiveFogWidth(-1, 15), 0.001);
        assertEquals(15.0, ExhaustionMath.effectiveFogWidth(-0.5, 15), 0.001);
        assertEquals(8.0, ExhaustionMath.effectiveFogWidth(-1, 8), 0.001);    // the fallback IS the config value, whatever it is
    }
}
