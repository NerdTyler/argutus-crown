package com.argutus.crown.logic;

/**
 * Silent occupation math for ArgutusCrown (SPEC §C8). An annexed or
 * occupied claim carries one number — its settling percentage (0..100)
 * — and that is all the player ever sees, plus a total garrison bill.
 * The occupation module dispatches ZERO notifications: no events, no
 * pings, no sabotage popups (SPEC §C0 / §C8). These are pure curves;
 * the silence is structural — there is nothing here that could notify.
 *
 * <p>Settling rises with time and accelerates on cores, with
 * co-ethnic/co-faith population share, and where institutions
 * (temples/schools) stand — institutions do the assimilating. It
 * stalls completely during renewed war and under atrocity/Dread
 * policies: frightened land doesn't settle. Foreignness (ethnic/faith
 * distance from the holder, 0..1) slows everything and inflates the
 * garrison bill; while unsettled, a claim yields reduced taxes via
 * {@link #taxFactor}.
 */
public final class OccupationMath {
    private OccupationMath() {}

    /**
     * One day of settling progress (percentage points). Returns 0 while
     * at war or under an atrocity stall. Otherwise the base rate is
     * scaled by foreignness (up to 70% slower for a wholly foreign
     * claim), core status (x1.5), co-population share (x0.5..x1.0), and
     * standing institutions (x1.35). Never negative.
     */
    public static double dailyDelta(double foreignness, boolean core, double coShare, boolean institutions,
                                    boolean atWar, boolean atrocityStall, double baseRate) {
        if (atWar || atrocityStall) return 0.0;
        double f = clamp01(foreignness);
        double rate = Math.max(0, baseRate)
                * (1.0 - 0.7 * f)
                * (core ? 1.5 : 1.0)
                * (0.5 + 0.5 * clamp01(coShare))
                * (institutions ? 1.35 : 1.0);
        return Math.max(0.0, rate);
    }

    /**
     * Garrison strength a claim demands: the base posting scaled up by
     * foreignness (up to x3 for a wholly foreign claim) and down as
     * settling rises — a fully settled claim needs no garrison at all.
     * Never negative.
     */
    public static double garrisonRequired(double settling, double foreignness, double base) {
        double s = Math.max(0.0, Math.min(100.0, settling));
        double g = Math.max(0, base) * (1.0 + 2.0 * clamp01(foreignness)) * (1.0 - s / 100.0);
        return Math.max(0.0, g);
    }

    /**
     * Tax yield multiplier for an occupied claim: at 0% settling the
     * claim yields only the {@code floor} fraction of its taxes; at
     * 100% it yields in full, interpolating linearly between.
     */
    public static double taxFactor(double settling, double floor) {
        double s = Math.max(0.0, Math.min(100.0, settling));
        return floor + (1.0 - floor) * s / 100.0;
    }

    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }
}
