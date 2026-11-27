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
public final class NpcsHook {

    private final Logger logger;
    private boolean resolved, ok;
    private Object manager;
    private Method recordsMethod;
    private Method rKind, rOwnerType, rOwnerId, rState;

    public NpcsHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        resolved = true;
        try {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("ArgutusNpcs");
            if (plugin == null) {
                logger.info("ArgutusNpcs not present - Crown citizen counts read as 0.");
                return false;
            }
            try { manager = plugin.getClass().getMethod("manager").invoke(plugin); }
            catch (NoSuchMethodException e) {
                // Fall back to the manager field, like Faith's hook tolerates.
                var f = plugin.getClass().getDeclaredField("manager");
                f.setAccessible(true);
                manager = f.get(plugin);
            }
            recordsMethod = manager.getClass().getMethod("records");
            Object probe = recordsMethod.invoke(manager);
            if (!(probe instanceof Collection<?> col) || col.isEmpty()) {
                // Class shape unknown until a record exists; resolve record methods lazily.
                ok = true;
                logger.info("ArgutusNpcs hooked (no citizen records yet).");
                return true;
            }
            Object rec = col.iterator().next();
            Class<?> recClass = rec.getClass();
            rKind = recClass.getMethod("kind");
            rOwnerType = recClass.getMethod("ownerType");
            rOwnerId = recClass.getMethod("ownerId");
            try { rState = recClass.getMethod("state"); } catch (NoSuchMethodException ignored) { rState = null; }
            ok = true;
            logger.info("ArgutusNpcs hooked - citizen counts live.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusNpcs hook failed (" + e.getMessage() + ") - citizen counts read as 0.");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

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
}
