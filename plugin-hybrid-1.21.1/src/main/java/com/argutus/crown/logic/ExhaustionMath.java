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
        return accrue(current, basePerDay, occupiedHomeClaims, occupiedPerClaim,
                scoreDeficit, deficitFactor, max, 0.0, 0.0);
    }

    /**
     * Phase 10 trailing term (Blockades §B6 consumption): a blockaded
     * faction's exhaustion also grows by {@code blockadePerDay} ×
     * {@code blockadePressure} (0..1, served by ArgutusBlockades'
     * blockadePressureOf; absence/no-data reads as pressure 0 and this
     * term contributes exactly nothing). The 7-arg form delegates here
     * with pressure 0, so pre-Phase-10 behaviour is byte-identical.
     */
    public static double accrue(double current, double basePerDay, int occupiedHomeClaims, double occupiedPerClaim,
                                double scoreDeficit, double deficitFactor, double max,
                                double blockadePerDay, double blockadePressure) {
        double cap = Math.max(0, max);
        double pressure = Math.max(0, Math.min(1, blockadePressure));
        double next = current + basePerDay
                + Math.max(0, occupiedHomeClaims) * occupiedPerClaim
                + Math.max(0, scoreDeficit) * deficitFactor
                + Math.max(0, blockadePerDay) * pressure;
        return Math.max(0.0, Math.min(cap, next));
    }

    /**
     * Letters §L7.2 consumption: the letter-borne declaration modifier.
     * Letters computes the verdict (its public declarationBonus string:
     * "legitimacy|exhaustionFactor|exhaustionDays|sanction"); Crown only
     * CONSUMES it: for the first {@code days} days of the war (war day
     * counting from 0), the declarer's accrual is scaled by
     * {@code factor} (Letters' ruled package: ×0.5 for 3 days; a
     * guaranteed channel earns the empty package — factor 1.0, 0 days —
     * per R61). Outside the window, or with no verdict, the factor is 1.
     */
    public static double declarationFactor(long warDay, double lettersFactor, int lettersDays) {
        if (lettersDays <= 0 || warDay < 0 || warDay >= lettersDays) return 1.0;
        if (lettersFactor <= 0) return 1.0;
        return Math.min(1.0, lettersFactor);
    }

    /** Apply a multiplicative modifier to ONE DAY's accrual delta (never to the standing score). */
    public static double scaleAccrual(double current, double accrued, double factor) {
        double f = Math.max(0, Math.min(1, factor));
        return current + (accrued - current) * f;
    }

    /** Parsed Letters declarationBonus verdict ("legitimacy|factor|days|sanction"); the empty package when unparseable. */
    public record DeclarationVerdict(double legitimacy, double factor, int days, boolean sanction) {
        public static final DeclarationVerdict EMPTY = new DeclarationVerdict(0, 1.0, 0, false);
    }

    public static DeclarationVerdict parseDeclarationBonus(String verdict) {
        if (verdict == null || verdict.isBlank()) return DeclarationVerdict.EMPTY;
        String[] p = verdict.split("\\|", 4);
        if (p.length < 3) return DeclarationVerdict.EMPTY;
        try {
            double leg = Double.parseDouble(p[0].trim());
            double factor = Double.parseDouble(p[1].trim());
            int days = Integer.parseInt(p[2].trim());
            boolean sanction = p.length >= 4 && Boolean.parseBoolean(p[3].trim());
            if (factor <= 0 || days < 0) return DeclarationVerdict.EMPTY;
            return new DeclarationVerdict(leg, factor, days, sanction);
        } catch (NumberFormatException e) { return DeclarationVerdict.EMPTY; }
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
