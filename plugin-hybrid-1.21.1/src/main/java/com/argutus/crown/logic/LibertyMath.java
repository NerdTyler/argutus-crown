package com.argutus.crown.logic;

/**
 * Subject liberty desire for ArgutusCrown (SPEC §C1). A subject's
 * desire for independence (0..100) is DERIVED — never set — from four
 * factors:
 *
 * <ul>
 *   <li><b>Relative strength</b> — a subject nearly as strong as its
 *       overlord chafes; one far stronger is capped (the ratio is
 *       clamped to 1.5 before scaling, so overwhelming strength
 *       saturates instead of exploding the score).</li>
 *   <li><b>Overlord legitimacy</b> — a legitimate overlord is obeyed;
 *       desire rises as legitimacy falls.</li>
 *   <li><b>Tribute burden</b> — the heavier the tribute (0..1 of the
 *       subject's means), the more it resents paying.</li>
 *   <li><b>Kinship</b> — shared faith/ideology (0..1) binds a subject
 *       to its overlord; strangers drift apart.</li>
 * </ul>
 *
 * Rising desire drives demands, then rebellion (war of independence);
 * the thresholds live in config/manager code, this class is only the
 * curve. The four weights are expected to sum to ~1; they are
 * normalized by their actual sum when positive so a config typo
 * cannot scale the whole score.
 */
public final class LibertyMath {
    private LibertyMath() {}

    /**
     * Liberty desire 0..100 from the four weighted factors.
     * {@code tributeBurden} and {@code kinship} are fractions (0..1);
     * {@code overlordLegitimacy} is a 0..100 score.
     */
    public static double desire(double subjectStrength, double overlordStrength, double overlordLegitimacy,
                                double tributeBurden, double kinship,
                                double wStrength, double wLegitimacy, double wBurden, double wKinship) {
        // Strength: ratio clamped 0..1.5, then scaled so parity = 2/3 of the factor's range.
        double ratio = subjectStrength / Math.max(1.0, overlordStrength);
        double strengthFactor = Math.max(0.0, Math.min(1.5, ratio)) / 1.5;
        // Legitimacy: a fully legitimate overlord contributes nothing to desire.
        double legitimacyFactor = 1.0 - clamp01(overlordLegitimacy / 100.0);
        // Burden: heavier tribute, more resentment.
        double burdenFactor = clamp01(tributeBurden);
        // Kinship: shared faith/ideology binds; none at all leaves the factor at full.
        double kinshipFactor = 1.0 - clamp01(kinship);

        double weightSum = wStrength + wLegitimacy + wBurden + wKinship;
        if (weightSum <= 0) return 0.0; // no weights configured: no derived pressure
        double weighted = (wStrength * strengthFactor + wLegitimacy * legitimacyFactor
                + wBurden * burdenFactor + wKinship * kinshipFactor) / weightSum;
        return Math.max(0.0, Math.min(100.0, 100.0 * weighted));
    }

    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }
}
