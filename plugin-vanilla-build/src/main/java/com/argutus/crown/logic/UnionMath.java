package com.argutus.crown.logic;

/**
 * Personal-union math for ArgutusCrown (SPEC §C11). A personal union
 * forms when one person stands first in the active lines of two
 * factions at once: the junior partner becomes a special-cased subject
 * of the senior — it keeps its own government, constitution, Director
 * and citizens; there is no tribute; mutual defense is automatic.
 * (The trigger evaluation on succession data ships in NPCs; this class
 * carries the union LIFE math: strain and the integration unlock.)
 *
 * <p>Unions are PER-GENERATION: every succession in either partner
 * re-tests the union, and a different heir in one line ends it cleanly
 * by inheritance law. The only peaceful full-merge path in the game —
 * the UNITED KINGDOM decision — unlocks when a union has held a full
 * generation with high legitimacy in BOTH partners.
 */
public final class UnionMath {
    private UnionMath() {}

    /**
     * Sentinel returned by {@link #strainAfter} when the sovereign has
     * changed: the union ENDS BY INHERITANCE (a different heir in one
     * line) rather than accumulating strain. Callers must check for
     * this value before treating the result as a strain score.
     */
    public static final double UNION_ENDED = -1.0;

    /**
     * The UNITED KINGDOM integration unlock: the union has lasted at
     * least one full generation ({@code unionDays >= generationDays})
     * AND both partners' legitimacy scores are at or above the floor.
     * Both boundaries are inclusive.
     */
    public static boolean integrationUnlocked(long unionDays, long generationDays,
                                              double seniorLegitimacy, double juniorLegitimacy, double floor) {
        return unionDays >= generationDays && seniorLegitimacy >= floor && juniorLegitimacy >= floor;
    }

    /**
     * Union strain after a day's (or an event's) developments. The
     * union's legitimacy in the junior partner depends on the sovereign
     * respecting its constitution: a violation adds
     * {@code violationWeight}; a succession re-test that the union
     * survives adds {@code retestWeight} (the friction of being
     * re-examined at all). Result clamped 0..100 — sustained strain
     * pushes dissolution at the next succession (manager/config side).
     *
     * <p>If {@code sovereignChanged} is true the union does not strain,
     * it ENDS: this method returns the {@link #UNION_ENDED} sentinel
     * (-1), meaning "union ends by inheritance" — a peaceful (or
     * contested) parting recorded by the gazette, not a strain score.
     */
    public static double strainAfter(double strain, boolean constitutionViolated, boolean successionRetest,
                                     boolean sovereignChanged, double violationWeight, double retestWeight) {
        if (sovereignChanged) return UNION_ENDED;
        double next = strain
                + (constitutionViolated ? violationWeight : 0.0)
                + (successionRetest ? retestWeight : 0.0);
        return Math.max(0.0, Math.min(100.0, next));
    }
}
