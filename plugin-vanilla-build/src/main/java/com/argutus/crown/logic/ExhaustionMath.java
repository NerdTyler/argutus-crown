package com.argutus.crown.logic;

/**
 * War exhaustion math for ArgutusCrown (SPEC §C3). Exhaustion is a
 * 0..100 score that accrues automatically during war (base daily rate,
 * occupied home claims, and a war-score deficit term — being beaten
 * wears a faction down faster) and recovers in peace. There are NO
 * player management surfaces: no ration sliders, no buttons — the
 * Director carries all upkeep (SPEC §C0).
 *
 * <p>The enemy's exhaustion is never shown exactly: it is fogged by
 * espionage access into a band (see {@link #foggedBand}); spies narrow
 * the band, they never remove it.
 */
public final class ExhaustionMath {
    private ExhaustionMath() {}

    /**
     * One day of accrual: current + base daily rate + one term per
     * occupied home claim + the score-deficit term (only a POSITIVE
     * deficit — losing — adds pressure; a surplus never subtracts).
     * The result is clamped to 0..{@code max}.
     */
    public static double accrue(double current, double basePerDay, int occupiedHomeClaims, double occupiedPerClaim,
                                double scoreDeficit, double deficitFactor, double max) {
        double cap = Math.max(0, max);
        double next = current + basePerDay
                + Math.max(0, occupiedHomeClaims) * occupiedPerClaim
                + Math.max(0, scoreDeficit) * deficitFactor;
        return Math.max(0.0, Math.min(cap, next));
    }

    /** One day of peacetime recovery: decreases by {@code perDay}, floored at 0. */
    public static double recover(double current, double perDay) {
        return Math.max(0.0, current - Math.max(0, perDay));
    }

    /**
     * Display band for an exhaustion value against the config thresholds:
     * below half the high threshold "LOW", below high "MODERATE", below
     * extreme "HIGH", at or above extreme "EXTREME" (the forced-peace
     * risk zone, SPEC §C3).
     */
    public static String band(double value, double high, double extreme) {
        if (value < high * 0.5) return "LOW";
        if (value < high) return "MODERATE";
        if (value < extreme) return "HIGH";
        return "EXTREME";
    }

    /**
     * The fogged estimate band shown for an ENEMY's exhaustion:
     * {value - fogWidth, value + fogWidth} clamped to the 0..100 scale.
     * The true value always lies inside the returned band.
     */
    public static double[] foggedBand(double value, double fogWidth) {
        double w = Math.max(0, fogWidth);
        return new double[]{Math.max(0.0, value - w), Math.min(100.0, value + w)};
    }

    /**
     * §C3 fog narrowing (1.1.0 consumer): NPCs' espionage API reports a
     * narrowed fog width for a viewer/target pair (contract:
     * {@code espionageFogWidth(viewer, target)} on the NPCs manager,
     * negative = no data). A reported width of 0 or more WINS over the
     * config default; any negative report (or an absent API) falls back
     * to the config default EXACTLY as Crown 1.0.0 behaved.
     */
    public static double effectiveFogWidth(double espionageWidth, double configDefault) {
        return espionageWidth >= 0 ? espionageWidth : Math.max(0, configDefault);
    }
}
