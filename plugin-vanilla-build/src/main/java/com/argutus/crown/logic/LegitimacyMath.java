package com.argutus.crown.logic;

import java.util.List;

/**
 * Legitimacy derivation for ArgutusCrown (SPEC §C4). Legitimacy is a
 * DERIVED, READ-MOSTLY score (0..100): weather made from a faction's
 * record — succession smoothness, constitutional obedience, faith
 * sanction, victories, reign longevity, pretender pressure.
 *
 * <p>NO-GRIND INVARIANT (SPEC §C4, tested in §C9): there is
 * deliberately NO method here — or anywhere — that sets, adds to, or
 * otherwise mutates a stored legitimacy score. The ONLY way legitimacy
 * exists is {@link #derive}: a pure function of a base value and an
 * append-only event ledger. Callers record EVENTS (with signed deltas);
 * the score is recomputed from the ledger every time it is read, with
 * each event's weight decaying by half-life so old glory and old sins
 * alike fade.
 */
public final class LegitimacyMath {
    private LegitimacyMath() {}

    /** One ledger entry: a signed legitimacy delta recorded on a given day. */
    public record Event(double delta, long day) {}

    /**
     * Derive the current legitimacy score: {@code base} plus every
     * event's delta decayed by {@code 0.5 ^ ((nowDay - day) /
     * halfLifeDays)}. Events dated in the future (day &gt; nowDay) are
     * ignored — the ledger cannot pre-pay legitimacy. A non-positive
     * half-life disables decay (events count at full weight forever).
     * The result is clamped to {@code min..max}. Pure: same inputs
     * always produce the same output, and an empty ledger yields
     * exactly {@code base} (clamped).
     */
    public static double derive(double base, List<Event> events, long nowDay, double halfLifeDays, double min, double max) {
        double score = base;
        if (events != null) {
            for (Event e : events) {
                if (e == null || e.day() > nowDay) continue; // future events do not exist yet
                double weight = halfLifeDays <= 0 ? 1.0
                        : Math.pow(0.5, (nowDay - e.day()) / halfLifeDays);
                score += e.delta() * weight;
            }
        }
        return Math.max(min, Math.min(max, score));
    }

    /** Display band: &lt;25 CRISIS, &lt;45 SHAKY, &lt;65 STABLE, &lt;85 STRONG, else REVERED. */
    public static String band(double score) {
        if (score < 25) return "CRISIS";
        if (score < 45) return "SHAKY";
        if (score < 65) return "STABLE";
        if (score < 85) return "STRONG";
        return "REVERED";
    }
}
