package com.argutus.crown.logic;

/**
 * Coalition trigger/exit math for ArgutusCrown (SPEC §C5). When a
 * faction's infamy crosses the config threshold, its neighbors are
 * invited into a coalition with a shared punitive war goal (humbling —
 * never annexation beyond members' own separate claims). Membership is
 * a stance, war is the only act, and there is no upkeep.
 *
 * <p>Exit uses a SEPARATE, lower threshold than entry (hysteresis): a
 * coalition does not flicker apart the moment infamy dips a point
 * below the line that formed it. It also dissolves outright once the
 * punitive war resolves, whatever the infamy.
 */
public final class CoalitionMath {
    private CoalitionMath() {}

    /** A coalition forms against a faction once its infamy reaches the threshold (inclusive). */
    public static boolean shouldForm(double infamy, double threshold) {
        return infamy >= threshold;
    }

    /**
     * A coalition exits when the punitive war has resolved, or when
     * infamy has fallen below the (lower) exit threshold.
     */
    public static boolean shouldExit(double infamy, double exitThreshold, boolean punitiveWarResolved) {
        return punitiveWarResolved || infamy < exitThreshold;
    }
}
