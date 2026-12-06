package com.argutus.crown.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusNpcs (softdepend) — same resolution path as
 * ArgutusFaith's hook: ArgutusNpcs#manager() -> NpcManager#records() of
 * NpcRecord (id/kind/role/ownerType/ownerId/anchorRef/state). Crown uses
 * it for citizen counts (mission conditions, subject strength) only;
 * without NPCs those inputs read as 0 and everything else still works.
 */
public final class NpcsHook implements RetryableHook {

    private final Logger logger;
    private boolean resolved, ok, hardFailed;
    private boolean transientLogged;
    private Object manager;
    private Method recordsMethod;
    private Method rKind, rOwnerType, rOwnerId, rState;
    // §C11 / §C3 (1.1.0): succession lines, the cited NPCs UnionMath
    // statics, and the espionage fog contract — all resolved lazily and
    // independently, so an older NPCs build degrades each seam alone.
    private boolean dynastyTried, espionageTried, unionMathTried;
    private Method dynastyLineMethod, espionageMethod;
    private Method umTrigger, umJunior, umSurvives;
    private Method rId, rName;

    public NpcsHook(Logger logger) { this.logger = logger; }

    // 1.2.1 (HIGH-1): transients (absent / not enabled / manager null)
    // never latch; genuine reflective failures hard-cache.
    private boolean resolve() {
        if (resolved) return ok;
        try {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("ArgutusNpcs");
            if (plugin == null || !plugin.isEnabled()) {
                if (!transientLogged) { transientLogged = true;
                    logger.info("ArgutusNpcs not present/enabled yet - Crown citizen counts retry at use time."); }
                return false;
            }
            try { manager = plugin.getClass().getMethod("manager").invoke(plugin); }
            catch (NoSuchMethodException e) {
                // Fall back to the manager field, like Faith's hook tolerates.
                var f = plugin.getClass().getDeclaredField("manager");
                f.setAccessible(true);
                manager = f.get(plugin);
            }
            if (manager == null) { // enabled but still building its manager: transient
                if (!transientLogged) { transientLogged = true;
                    logger.info("ArgutusNpcs manager not built yet - Crown citizen counts retry at use time."); }
                return false;
            }
            recordsMethod = manager.getClass().getMethod("records");
            Object probe = recordsMethod.invoke(manager);
            if (!(probe instanceof Collection<?> col) || col.isEmpty()) {
                // Class shape unknown until a record exists; resolve record methods lazily.
                ok = true; resolved = true;
                logger.info("ArgutusNpcs hooked (no citizen records yet).");
                return true;
            }
            Object rec = col.iterator().next();
            Class<?> recClass = rec.getClass();
            rKind = recClass.getMethod("kind");
            rOwnerType = recClass.getMethod("ownerType");
            rOwnerId = recClass.getMethod("ownerId");
            try { rState = recClass.getMethod("state"); } catch (NoSuchMethodException ignored) { rState = null; }
            ok = true; resolved = true;
            logger.info("ArgutusNpcs hooked - citizen counts live.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusNpcs hook failed (" + e.getMessage() + ") - citizen counts read as 0.");
            ok = false; resolved = true; hardFailed = true;
            return false;
        }
    }

    public boolean available() { return resolve(); }
    @Override public String hookName() { return "ArgutusNpcs"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return hardFailed; }

    /** Alive CITIZEN records per owning faction (ownerType FACTION). */
    public Map<UUID, Integer> citizensPerFaction() {
        Map<UUID, Integer> out = new HashMap<>();
        if (!resolve()) return out;
        try {
            Object all = recordsMethod.invoke(manager);
            if (!(all instanceof Collection<?> col)) return out;
            for (Object rec : col) {
                if (rec == null) continue;
                if (rKind == null) { // lazy record-method resolution (first non-empty read)
                    Class<?> recClass = rec.getClass();
                    rKind = recClass.getMethod("kind");
                    rOwnerType = recClass.getMethod("ownerType");
                    rOwnerId = recClass.getMethod("ownerId");
                    try { rState = recClass.getMethod("state"); } catch (NoSuchMethodException ignored) { rState = null; }
                }
                if (!"CITIZEN".equalsIgnoreCase(String.valueOf(rKind.invoke(rec)))) continue;
                if (!"FACTION".equalsIgnoreCase(String.valueOf(rOwnerType.invoke(rec)))) continue;
                if (rState != null) {
                    String st = String.valueOf(rState.invoke(rec));
                    if ("DEAD".equals(st) || "QUIT".equals(st)) continue;
                }
                try {
                    UUID owner = UUID.fromString(String.valueOf(rOwnerId.invoke(rec)));
                    out.merge(owner, 1, Integer::sum);
                } catch (IllegalArgumentException ignored) {}
            }
        } catch (ReflectiveOperationException ignored) {}
        return out;
    }

    public int citizensOf(UUID factionId) {
        return citizensPerFaction().getOrDefault(factionId, 0);
    }

    // ------------------------------------------------------------------
    // §C11 succession lines (NPCs §28.13 data model, shipped in NPCs
    // v1.1): NpcManager#dynastyLine(String factionId) returns the
    // faction's ACTIVE line of succession as person/record ids, first
    // in line at index 0 — recomputed live under the current
    // government. Crown reads it; Crown never writes NPCs data.
    // ------------------------------------------------------------------

    /** The faction's active succession line (person ids, first at index 0); empty when NPCs or the line is unavailable. */
    public java.util.List<String> successionLine(UUID factionId) {
        if (!resolve() || factionId == null) return java.util.List.of();
        if (!dynastyTried) {
            dynastyTried = true;
            try { dynastyLineMethod = manager.getClass().getMethod("dynastyLine", String.class); }
            catch (NoSuchMethodException e) {
                logger.info("ArgutusNpcs exposes no dynastyLine(String) - personal-union formation from succession data is dormant.");
            }
        }
        if (dynastyLineMethod == null) return java.util.List.of();
        try {
            Object out = dynastyLineMethod.invoke(manager, factionId.toString());
            if (out instanceof java.util.List<?> list) {
                java.util.List<String> ids = new java.util.ArrayList<>();
                for (Object o : list) if (o != null) ids.add(String.valueOf(o));
                return ids;
            }
        } catch (ReflectiveOperationException ignored) {}
        return java.util.List.of();
    }

    /** The person standing FIRST in the faction's active line, or null when no line data exists. */
    public String firstInLine(UUID factionId) {
        var line = successionLine(factionId);
        return line.isEmpty() ? null : line.get(0);
    }

    /** Display name of a person/record id (the sovereign's name for union records); "" when unknown. */
    public String personName(String personId) {
        if (!resolve() || personId == null || personId.isEmpty()) return "";
        try {
            Object all = recordsMethod.invoke(manager);
            if (!(all instanceof Collection<?> col)) return "";
            for (Object rec : col) {
                if (rec == null) continue;
                if (rId == null) {
                    rId = rec.getClass().getMethod("id");
                    try { rName = rec.getClass().getMethod("name"); } catch (NoSuchMethodException ignored) { rName = null; }
                }
                if (personId.equals(String.valueOf(rId.invoke(rec))))
                    return rName == null ? "" : String.valueOf(rName.invoke(rec));
            }
        } catch (ReflectiveOperationException ignored) {}
        return "";
    }

    // ------------------------------------------------------------------
    // The union TRIGGER math is NPCs' (NPCs SPEC §28.13, logic/
    // UnionMath.java) — Crown CITES it reflectively and never
    // re-implements it. If the class cannot be loaded (an NPCs build
    // without it), the documented fallback is the published rule
    // itself: same person first in both lines; fewer claims is
    // junior, ties to the later line; survival = the head still heads
    // the line. The fallback exists only so a missing class degrades
    // instead of crashing — the evaluated rule is identical.
    // ------------------------------------------------------------------

    private boolean resolveUnionMath() {
        if (unionMathTried) return umTrigger != null;
        try {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("ArgutusNpcs");
            // 1.2.1: absent / not-yet-enabled is transient - never latch it.
            if (plugin == null || !plugin.isEnabled()) return false;
            unionMathTried = true;
            Class<?> um = Class.forName("com.argutus.npcs.logic.UnionMath", true, plugin.getClass().getClassLoader());
            umTrigger = um.getMethod("unionTrigger", String.class, String.class);
            umJunior = um.getMethod("juniorPartner", String.class, int.class, String.class, int.class);
            umSurvives = um.getMethod("unionSurvivesSuccession", String.class, String.class);
            logger.info("NPCs UnionMath hooked - Crown cites the shipped trigger math for personal unions.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.info("NPCs UnionMath not loadable (" + e.getMessage() + ") - union trigger falls back to the published §28.13 rule.");
            umTrigger = null;
            return false;
        }
    }

    /** NPCs UnionMath.unionTrigger: the same person heads both active lines. */
    public boolean unionTrigger(String firstOfLineA, String firstOfLineB) {
        if (resolveUnionMath()) {
            try { return Boolean.TRUE.equals(umTrigger.invoke(null, firstOfLineA, firstOfLineB)); }
            catch (ReflectiveOperationException ignored) {}
        }
        return firstOfLineA != null && firstOfLineA.equals(firstOfLineB);
    }

    /** NPCs UnionMath.juniorPartner: fewer claims is junior; ties break to the later-succeeding line (B). Returns the junior's faction id string. */
    public String juniorPartner(UUID a, int claimsA, UUID b, int claimsB) {
        if (resolveUnionMath()) {
            try {
                Object out = umJunior.invoke(null, a.toString(), claimsA, b.toString(), claimsB);
                if (out != null) return String.valueOf(out);
            } catch (ReflectiveOperationException ignored) {}
        }
        if (claimsA == claimsB) return b.toString();
        return claimsA < claimsB ? a.toString() : b.toString();
    }

    /** NPCs UnionMath.unionSurvivesSuccession: the union head still heads this line after a succession. */
    public boolean unionSurvivesSuccession(String unionHeadId, String newFirstOfLine) {
        if (resolveUnionMath()) {
            try { return Boolean.TRUE.equals(umSurvives.invoke(null, unionHeadId, newFirstOfLine)); }
            catch (ReflectiveOperationException ignored) {}
        }
        return unionHeadId != null && unionHeadId.equals(newFirstOfLine);
    }

    // ------------------------------------------------------------------
    // §C3 espionage fog contract: NPCs will expose on its manager a
    // public espionageFogWidth(UUID viewer, UUID target) returning a
    // double — the narrowed fog width for that pair, negative = no
    // data. Espionage lands in a later NPCs wave; until the method
    // exists this returns -1 and Crown uses the config default,
    // behaving exactly as 1.0.0.
    // ------------------------------------------------------------------

    /** Narrowed enemy-exhaustion fog width from NPCs espionage, or a negative value when no data exists. */
    public double espionageFogWidth(UUID viewerFaction, UUID targetFaction) {
        if (!resolve() || viewerFaction == null || targetFaction == null) return -1;
        if (!espionageTried) {
            espionageTried = true;
            try { espionageMethod = manager.getClass().getMethod("espionageFogWidth", UUID.class, UUID.class); }
            catch (NoSuchMethodException e) { espionageMethod = null; } // espionage not shipped yet: config fog rules
        }
        if (espionageMethod == null) return -1;
        try {
            Object out = espionageMethod.invoke(manager, viewerFaction, targetFaction);
            return out instanceof Number n ? n.doubleValue() : -1;
        } catch (ReflectiveOperationException e) { return -1; }
    }
}
