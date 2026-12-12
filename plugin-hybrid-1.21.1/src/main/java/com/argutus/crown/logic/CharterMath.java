package com.argutus.crown.logic;

import java.util.List;
import java.util.Map;

/**
 * Charter & frontier math for ArgutusCrown (SPEC §C12). Pure functions
 * only — no Bukkit types — so the whole §C12.13 test list runs here.
 *
 * QC3 (the build's first proof, recorded in SPEC §C12's implementation
 * record): a structure-at-position query DOES exist as public API,
 * identically in both platform API jars (Paper 26.3 and Paper 1.21.1):
 * Chunk#getStructures(), World#getStructures(int,int),
 * World#hasStructureAt(Position, Structure) and
 * GeneratedStructure#getBoundingBox() give true bounds with no NMS.
 * The NMS route itself is NOT identical across the variants (26.3's
 * structure registry/constants differ from 1.21.1's) and is not used;
 * structures are resolved by registry key string on both variants.
 * Detection is query-first with the spec's locate-polling baseline as
 * the automatic fallback (CharterManager.pollDiscoveries).
 */
public final class CharterMath {
    private CharterMath() {}

    // ---------------------------------------------------------- classes (§C12.1, §C12.12 design defaults)

    public record ClassSpec(double fee, int radiusChunks, int days) {}

    public static ClassSpec classSpec(String clazz, ClassSpec personal, ClassSpec standard, ClassSpec grand) {
        return switch (clazz == null ? "" : clazz.toUpperCase()) {
            case "PERSONAL" -> personal;
            case "GRAND" -> grand;
            default -> standard;
        };
    }

    // ---------------------------------------------------------- structure table (§C12.3)

    /**
     * One structure type of the frontier table. {@code keyPrefix} matches
     * Bukkit registry keys by path prefix (village_plains, shipwreck_beached,
     * ocean_ruin_cold, mineshaft_mesa, ruined_portal_nether all fold into
     * their spec type). {@code dimension}: ANY / NETHER / END — dimension-
     * flagged types only count under a charter of that dimension (the
     * charter's world IS its dimension, §C12.1 R18).
     */
    public record StructureTypeDef(String id, boolean major, int vicinity, String keyPrefix, String dimension) {
        public boolean matchesRegistryKey(String path) {
            return path != null && (path.equals(keyPrefix) || path.startsWith(keyPrefix + "_") || path.startsWith(keyPrefix + "/"));
        }
    }

    public static final List<StructureTypeDef> STRUCTURE_TYPES = List.of(
            // MAJOR (§C12.3)
            new StructureTypeDef("village", true, 96, "village", "ANY"),
            new StructureTypeDef("stronghold", true, 128, "stronghold", "ANY"),
            new StructureTypeDef("ocean_monument", true, 96, "monument", "ANY"),
            new StructureTypeDef("ancient_city", true, 96, "ancient_city", "ANY"),
            new StructureTypeDef("trial_chambers", true, 80, "trial_chambers", "ANY"),
            new StructureTypeDef("woodland_mansion", true, 112, "mansion", "ANY"),
            new StructureTypeDef("nether_fortress", true, 96, "fortress", "NETHER"),
            new StructureTypeDef("bastion_remnant", true, 96, "bastion_remnant", "NETHER"),
            new StructureTypeDef("end_city", true, 96, "end_city", "END"),
            // MINOR (§C12.3)
            new StructureTypeDef("mineshaft", false, 48, "mineshaft", "ANY"),
            new StructureTypeDef("pillager_outpost", false, 48, "pillager_outpost", "ANY"),
            new StructureTypeDef("shipwreck", false, 48, "shipwreck", "ANY"),
            new StructureTypeDef("ocean_ruins", false, 48, "ocean_ruin", "ANY"),
            new StructureTypeDef("buried_treasure", false, 48, "buried_treasure", "ANY"),
            new StructureTypeDef("desert_pyramid", false, 48, "desert_pyramid", "ANY"),
            new StructureTypeDef("jungle_temple", false, 48, "jungle_pyramid", "ANY"),
            new StructureTypeDef("witch_hut", false, 48, "swamp_hut", "ANY"),
            new StructureTypeDef("igloo", false, 48, "igloo", "ANY"),
            new StructureTypeDef("ruined_portal", false, 48, "ruined_portal", "ANY"));

    public static StructureTypeDef typeById(String id) {
        for (StructureTypeDef t : STRUCTURE_TYPES) if (t.id().equals(id)) return t;
        return null;
    }

    public static StructureTypeDef typeForRegistryKey(String path) {
        if (path == null) return null;
        for (StructureTypeDef t : STRUCTURE_TYPES) if (t.matchesRegistryKey(path)) return t;
        return null;
    }

    /** Dimension flag of a world name: nether/end by the vanilla world-name convention, else overworld (ANY). */
    public static String dimensionOfWorld(String world) {
        if (world == null) return "ANY";
        String w = world.toLowerCase();
        if (w.endsWith("_nether")) return "NETHER";
        if (w.endsWith("_the_end")) return "END";
        return "ANY";
    }

    public static boolean typeAllowedIn(StructureTypeDef t, String world) {
        return t != null && ("ANY".equals(t.dimension()) || t.dimension().equals(dimensionOfWorld(world)));
    }

    // ---------------------------------------------------------- region geometry (§C12.1)

    /** Circle of chunks: (cx,cz) is inside the charter centred on (centerCx,centerCz) with the given radius. */
    public static boolean regionContains(int centerCx, int centerCz, int radius, int cx, int cz) {
        long dx = (long) cx - centerCx, dz = (long) cz - centerCz, r = Math.max(0, radius);
        return dx * dx + dz * dz <= r * r;
    }

    /** Horizontal distance from a point to an anchor (blocks). */
    public static double distance(double x, double z, double ax, double az) {
        return Math.hypot(x - ax, z - az);
    }

    /** The discovery registry key: one anchor of one type is one instance, forever (§C12.3 dedupe). */
    public static String anchorKey(String world, String typeId, int x, int y, int z) {
        return world + "|" + typeId + "|" + x + "|" + y + "|" + z;
    }

    /** The Factions claim key ("world:cx:cz") of the chunk holding a block position. */
    public static String claimKeyOf(String world, int blockX, int blockZ) {
        return world + ":" + Math.floorDiv(blockX, 16) + ":" + Math.floorDiv(blockZ, 16);
    }

    // ---------------------------------------------------------- attribution (§C12.6)

    /** A charter that could take a discovery: it covers the anchor, is ACTIVE, and its holder is the discoverer's side. */
    public record Candidate(String charterId, boolean grand, long seq) {}

    /**
     * First-visit attribution (§C12.6): among the discoverer-side charters
     * covering the instance, a GRAND charter suppresses every non-GRAND
     * rival; among equals the earliest-issued charter wins. Returns the
     * winning charter id, or null when no charter may take the discovery
     * (unchartered finds discover nothing, §C12.3).
     */
    public static String attribute(List<Candidate> candidates) {
        if (candidates == null || candidates.isEmpty()) return null;
        boolean anyGrand = candidates.stream().anyMatch(Candidate::grand);
        Candidate best = null;
        for (Candidate c : candidates) {
            if (anyGrand && !c.grand()) continue;
            if (best == null || c.seq() < best.seq()) best = c;
        }
        return best == null ? null : best.charterId();
    }

    /** GRAND exclusivity at issue (§C12.6): two GRAND regions overlap when their circles touch. */
    public static boolean regionsOverlap(int acx, int acz, int ar, int bcx, int bcz, int br) {
        double d = Math.hypot((double) acx - bcx, (double) acz - bcz);
        return d <= (double) ar + br;
    }

    // ---------------------------------------------------------- clocks (§C12.8)

    public static boolean charterActive(String state, long today, long expiryDay) {
        return "ACTIVE".equals(state) && today <= expiryDay;
    }

    /** Rights (gating) survive expiry by the grace period; the charter itself does not (§C12.8). */
    public static boolean gatingLive(long today, long expiryDay, long graceDays, String state) {
        return !"VOIDED".equals(state) && !"TRANSFERRED-OUT".equals(state) && today <= expiryDay + Math.max(0, graceDays);
    }

    public static double renewalFee(double fee, double renewalFactor) {
        return Math.max(0, fee) * Math.max(0, renewalFactor);
    }

    // ---------------------------------------------------------- money (§C12.2, §C12.4 — transfers only, never a faucet)

    /** No burned money (Tyler 2026-12-11): a closing charter's bounty
     *  residual — fees in minus bounties/rebates paid under it, never
     *  below 0 and never more than the fund actually holds — returns
     *  to its funder instead of stranding in the pooled fund. */
    public static double bountyResidual(double feesIn, double paidOut, double fundBalance) {
        double residual = Math.max(0, feesIn) - Math.max(0, paidOut);
        return Math.max(0, Math.min(residual, Math.max(0, fundBalance)));
    }

    /** The fund pays only what fees put in (R17): a bounty payable is min(nominal, fund balance), floored at 0. */
    public static double bountyPayable(double nominal, double fundBalance) {
        return Math.max(0, Math.min(Math.max(0, nominal), Math.max(0, fundBalance)));
    }

    /** Factions' tiered claim price, CITED from Factions ClaimCost (25/40/50 at 0-9 / 10-19 / 20+ held; founding free). */
    public static double claimPrice(int claimsHeld, double tier1, double tier2, double tier3) {
        if (claimsHeld <= 0) return 0;
        if (claimsHeld < 10) return tier1;
        if (claimsHeld < 20) return tier2;
        return tier3;
    }

    public static double discountedPrice(double price, double factor) {
        return Math.max(0, price) * Math.max(0, factor);
    }

    public static double compensation(double claimCost, double fraction) {
        return Math.max(0, claimCost) * Math.max(0, fraction);
    }

    // ---------------------------------------------------------- prospects (§C12.5)

    public static final int SCAN_CAP_PER_TYPE = 64;

    /**
     * Bounded tally over a flat block-type array: counts the watched types
     * with a per-type cap and an early exit once every watched type is
     * capped. This is the exact loop shape the live chunk scan runs (on a
     * chunk snapshot, off the main thread) — its cost is measured in the
     * test suite per R14.
     */
    public static Map<String, Integer> tally(int[] blockTypes, Map<Integer, String> watch, int capPerType) {
        java.util.Map<String, Integer> counts = new java.util.LinkedHashMap<>();
        for (String name : watch.values()) counts.putIfAbsent(name, 0);
        if (blockTypes == null || watch.isEmpty()) return counts;
        int cap = Math.max(1, capPerType);
        // Array-indexed fast path (the R14 measurement shape): slot per
        // watched name, code -> slot lookup table, no boxing in the loop.
        java.util.List<String> names = new java.util.ArrayList<>(new java.util.LinkedHashSet<>(watch.values()));
        int maxCode = 0;
        for (int code : watch.keySet()) maxCode = Math.max(maxCode, code);
        int[] slotByCode = new int[maxCode + 1];
        java.util.Arrays.fill(slotByCode, -1);
        for (var e : watch.entrySet()) slotByCode[e.getKey()] = names.indexOf(e.getValue());
        int[] slots = new int[names.size()];
        int capped = 0;
        for (int t : blockTypes) {
            if (t < 0 || t > maxCode) continue;
            int slot = slotByCode[t];
            if (slot < 0) continue;
            if (slots[slot] < cap) {
                slots[slot]++;
                if (slots[slot] == cap) capped++;
            }
            if (capped == names.size()) break; // early exit: every watched type is capped
        }
        for (int i = 0; i < names.size(); i++) counts.put(names.get(i), slots[i]);
        return counts;
    }

    /** Prospect verdict from tallies (§C12.5): region-level, approximate, carries no rights. "" = nothing notable. */
    public static String prospectFor(Map<String, Integer> counts) {
        if (counts == null) return "";
        if (counts.getOrDefault("SPAWNER", 0) >= 2) return "spawner cache suspected";
        if (counts.getOrDefault("SCULK", 0) >= 8) return "deep dark below";
        if (counts.getOrDefault("ANCIENT_DEBRIS", 0) >= 2) return "debris-bearing strata";
        if (counts.getOrDefault("AMETHYST", 0) + counts.getOrDefault("CALCITE", 0) >= 12) return "geode field";
        return "";
    }
}
