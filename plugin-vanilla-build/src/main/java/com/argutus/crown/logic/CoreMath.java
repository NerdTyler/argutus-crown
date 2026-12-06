package com.argutus.crown.logic;

/**
 * Core formation math for ArgutusCrown (SPEC §C2). Cores are AUTOMATIC
 * AND INVISIBLE — no button, no menu action, ever: a held claim becomes
 * a core by long holding plus demographic weight (the holder's
 * race/faith share of the claim's population). Core status only changes
 * other math (occupation settling speed, resistance cost); it is shown
 * in info views as a fact, never as a task.
 *
 * <p>Both inputs are plain numbers: {@code heldDays} is how long the
 * claim has been held, {@code demographicShare} is the holder's share
 * of the claim's population as a fraction (0..1). The thresholds
 * ({@code coreDays}, {@code coreShare}) come from config.
 */
public final class CoreMath {
    private CoreMath() {}

    /**
     * True when the claim has been held at least {@code coreDays} AND
     * the holder's demographic share is at least {@code coreShare}.
     * Both boundaries are inclusive.
     */
    public static boolean isCore(long heldDays, double demographicShare, long coreDays, double coreShare) {
        return heldDays >= coreDays && demographicShare >= coreShare;
    }

    /**
     * Progress toward core status, 0..1: the SMALLER of the two ratios
     * (time held / time required, demographic share / share required),
     * clamped to 0..1. A claim is only as close to coring as its weaker
     * leg. A non-positive threshold counts as already satisfied (ratio 1).
     */
    public static double coreProgress(long heldDays, double demographicShare, long coreDays, double coreShare) {
        double timeRatio = coreDays <= 0 ? 1.0 : Math.max(0, heldDays) / (double) coreDays;
        double shareRatio = coreShare <= 0 ? 1.0 : demographicShare / coreShare;
        double progress = Math.min(timeRatio, shareRatio);
        return Math.max(0.0, Math.min(1.0, progress));
    }
}
