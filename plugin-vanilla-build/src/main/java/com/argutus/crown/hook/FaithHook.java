package com.argutus.crown.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * §C10 trace: the Faith interlock — temple/holy-site reads feeding §C2 claim computation (§C10).
 * Reflective hook into ArgutusFaith (softdepend), via its public plugin
 * API (stateFaithOf / majorityFaithOf / religionName / censurePressure /
 * isHolySiteHeldBy) plus the manager's temple registry for holy-site
 * claim computation (Temple: religionId(), factionId(), locRef()
 * "world;x;y;z", holySite(), tier()). Without Faith, faith inputs read
 * as none and holy-site claims simply never generate.
 */
public final class FaithHook implements RetryableHook {

    public record HolySite(String religionId, UUID holderFaction, String claimKey, String tier) {}

    private final Logger logger;
    private boolean resolved, ok, hardFailed;
    private boolean transientLogged;
    private Object plugin;
    private Method stateFaithOf, majorityFaithOf, religionName, censurePressure;
    private Method managerMethod, managerData;
    private Field dataTemples;
    private Method tReligion, tFaction, tLocRef, tHoly, tTier;

    public FaithHook(Logger logger) { this.logger = logger; }

    // 1.2.1 (HIGH-1): transients never latch; genuine failures hard-cache.
    private boolean resolve() {
        if (resolved) return ok;
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusFaith");
            if (p == null || !p.isEnabled()) {
                if (!transientLogged) { transientLogged = true;
                    logger.info("ArgutusFaith not present/enabled yet - Crown faith inputs retry at use time."); }
                return false;
            }
            plugin = p;
            Class<?> pc = p.getClass();
            stateFaithOf = pc.getMethod("stateFaithOf", UUID.class);
            majorityFaithOf = pc.getMethod("majorityFaithOf", UUID.class);
            religionName = pc.getMethod("religionName", String.class);
            censurePressure = pc.getMethod("censurePressure", UUID.class);
            // Temple registry via manager().data().temples (best effort; holy claims degrade without it).
            // 1.2.1: a null manager/data here is a TRANSIENT (Faith still
            // enabling) - the seam stays unresolved and allTemplesRaw()
            // retries it at use time; it never poisons the main hook.
            try {
                managerMethod = pc.getMethod("manager");
                Object mgr = managerMethod.invoke(p);
                if (mgr == null) throw new IllegalStateException("Faith manager not built yet");
                managerData = mgr.getClass().getMethod("data");
                Object data = managerData.invoke(mgr);
                if (data == null) throw new IllegalStateException("Faith data not built yet");
                dataTemples = data.getClass().getField("temples");
                Object temples = dataTemples.get(data);
                if (temples instanceof Map<?, ?> map && !map.isEmpty()) {
                    Object t = map.values().iterator().next();
                    Class<?> tc = t.getClass();
                    tReligion = tc.getMethod("religionId");
                    tFaction = tc.getMethod("factionId");
                    tLocRef = tc.getMethod("locRef");
                    tHoly = tc.getMethod("holySite");
                    tTier = tc.getMethod("tier");
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) { /* holy-site claims degrade */ }
            ok = true; resolved = true;
            logger.info("ArgutusFaith hooked - sanction + holy-site claims live.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusFaith hook failed (" + e.getMessage() + ") - faith inputs off.");
            ok = false; resolved = true; hardFailed = true;
            return false;
        }
    }

    public boolean available() { return resolve(); }
    @Override public String hookName() { return "ArgutusFaith"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return hardFailed; }

    public String stateFaithOf(UUID factionId) {
        if (!resolve() || factionId == null) return "";
        try { Object r = stateFaithOf.invoke(plugin, factionId); return r == null ? "" : String.valueOf(r); }
        catch (ReflectiveOperationException e) { return ""; }
    }

    public String majorityFaithOf(UUID factionId) {
        if (!resolve() || factionId == null) return "";
        try { Object r = majorityFaithOf.invoke(plugin, factionId); return r == null ? "" : String.valueOf(r); }
        catch (ReflectiveOperationException e) { return ""; }
    }

    public String religionName(String id) {
        if (!resolve() || id == null || id.isEmpty()) return id == null ? "" : id;
        try { Object r = religionName.invoke(plugin, id); return r == null ? id : String.valueOf(r); }
        catch (ReflectiveOperationException e) { return id; }
    }

    /** Faith's censure pressure on a faction's ruler (0 = the faith is at peace with the crown). */
    public double censurePressure(UUID factionId) {
        if (!resolve() || factionId == null) return 0;
        try { return ((Number) censurePressure.invoke(plugin, factionId)).doubleValue(); }
        catch (ReflectiveOperationException e) { return 0; }
    }

    /** Temples of any faith registered to a faction (mission TEMPLES condition). */
    public int templesOfFaction(UUID factionId) {
        int count = 0;
        for (var t : allTemplesRaw()) if (factionId.equals(t.holder)) count++;
        return count;
    }

    private record TempleRaw(String religionId, UUID holder, String locRef, boolean holy, String tier) {}

    private List<TempleRaw> allTemplesRaw() {
        List<TempleRaw> out = new ArrayList<>();
        if (!resolve() || managerMethod == null) return out;
        try {
            if (dataTemples == null) { // temple seam was transient at resolve time; retry it now
                Object mgr0 = managerMethod.invoke(plugin);
                if (mgr0 == null) return out;
                if (managerData == null) managerData = mgr0.getClass().getMethod("data");
                Object data0 = managerData.invoke(mgr0);
                if (data0 == null) return out;
                dataTemples = data0.getClass().getField("temples");
            }
            if (tReligion == null) { // registry was empty at resolve time; try once more now
                Object mgr = managerMethod.invoke(plugin);
                Object data = managerData.invoke(mgr);
                Object temples = dataTemples.get(data);
                if (temples instanceof Map<?, ?> map && !map.isEmpty()) {
                    Object t = map.values().iterator().next();
                    Class<?> tc = t.getClass();
                    tReligion = tc.getMethod("religionId");
                    tFaction = tc.getMethod("factionId");
                    tLocRef = tc.getMethod("locRef");
                    tHoly = tc.getMethod("holySite");
                    tTier = tc.getMethod("tier");
                } else return out;
            }
            Object mgr = managerMethod.invoke(plugin);
            Object data = managerData.invoke(mgr);
            Object temples = dataTemples.get(data);
            if (temples instanceof Map<?, ?> map) for (Object t : map.values()) {
                out.add(new TempleRaw((String) tReligion.invoke(t), (UUID) tFaction.invoke(t),
                        (String) tLocRef.invoke(t), Boolean.TRUE.equals(tHoly.invoke(t)), (String) tTier.invoke(t)));
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
        return out;
    }

    /** Claim keys of every chunk holding a temple registered to the faction (occupation institutions input). */
    public java.util.Set<String> templeClaimKeysOfFaction(UUID factionId) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (var t : allTemplesRaw()) if (factionId.equals(t.holder)) {
            String key = claimKeyOf(t.locRef);
            if (key != null) out.add(key);
        }
        return out;
    }

    /** All registered holy sites, with the claim key of the chunk they stand in. */
    public List<HolySite> holySites() {
        List<HolySite> out = new ArrayList<>();
        for (TempleRaw t : allTemplesRaw()) {
            if (!t.holy()) continue;
            String key = claimKeyOf(t.locRef());
            if (key != null) out.add(new HolySite(t.religionId(), t.holder, key, t.tier()));
        }
        return out;
    }

    /** Faith locRef "world;blockX;blockY;blockZ" -> Factions claim key "world:chunkX:chunkZ". */
    static String claimKeyOf(String locRef) {
        if (locRef == null) return null;
        String[] p = locRef.split(";");
        if (p.length != 4) return null;
        try {
            int x = Integer.parseInt(p[1].trim()), z = Integer.parseInt(p[3].trim());
            return p[0] + ":" + Math.floorDiv(x, 16) + ":" + Math.floorDiv(z, 16);
        } catch (NumberFormatException e) { return null; }
    }
}
