package com.argutus.crown.logic;

/**
 * Claim lifetime math for ArgutusCrown (SPEC §C2). Claims are
 * diplomatic objects — pressed for a cheaper war and annexation rights
 * over one claim, or renounced as a diplomatic chip. They EXPIRE after
 * a config lifetime unless renewed, and renewal is by PRESENCE: a
 * holder's own nearby claims (or the claim itself) keep it alive. No
 * chore surface: presence is measured from holdings the faction
 * already has, never from a player going somewhere to click something
 * (SPEC §C0).
 *
 * <p>Claim keys are {@code "world:x:z"} strings (chunk coordinates),
 * the same key shape the rest of the Argutus stack uses for claims.
 */
public final class ClaimMath {
    private ClaimMath() {}

    /** A claim expires once {@code expiryDays} have passed since its last renewal (inclusive). */
    public static boolean expired(long lastRenewedDay, long nowDay, long expiryDays) {
        return nowDay - lastRenewedDay >= expiryDays;
    }

    /** Presence renews a claim when a friendly holding is within {@code maxDistance} chunks (inclusive). */
    public static boolean presenceRenews(int chunkDistance, int maxDistance) {
        return chunkDistance <= maxDistance;
    }

    /**
     * Chebyshev distance (in chunks) between two claim keys
     * {@code "world:x:z"}: max(|dx|, |dz|) when both keys name the same
     * world. Cross-world pairs and malformed keys return
     * {@link Integer#MAX_VALUE} — infinitely far, so presence renewal
     * and any other range check fail closed.
     */
    public static int chunkDistance(String claimKeyA, String claimKeyB) {
        long[] a = parse(claimKeyA);
        long[] b = parse(claimKeyB);
        if (a == null || b == null) return Integer.MAX_VALUE;
        if (!worldOf(claimKeyA).equals(worldOf(claimKeyB))) return Integer.MAX_VALUE;
        long d = Math.max(Math.abs(a[0] - b[0]), Math.abs(a[1] - b[1]));
        return d >= Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) d;
    }

    /** World segment of a claim key, or "" when malformed. */
    private static String worldOf(String key) {
        if (key == null) return "";
        int first = key.indexOf(':');
        return first < 0 ? "" : key.substring(0, first);
    }

    /** Parses {x, z} out of a "world:x:z" key, or null when malformed. */
    private static long[] parse(String key) {
        if (key == null) return null;
        String[] p = key.split(":", -1);
        if (p.length != 3 || p[0].isEmpty()) return null;
        try {
            return new long[]{Long.parseLong(p[1]), Long.parseLong(p[2])};
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
