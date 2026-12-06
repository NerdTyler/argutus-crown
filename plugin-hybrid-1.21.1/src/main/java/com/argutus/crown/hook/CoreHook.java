package com.argutus.crown.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.logging.Logger;

/**
 * §C10 trace: the Annals interlock — Crown's chronicle writes ride ArgutusCore (§C10).
 * Reflective hook into ArgutusCore's Annals (softdepend): the append-only
 * world chronicle. Crown records its significant events (subjugations,
 * integrations, releases, unions, United Kingdoms, coalition formations,
 * pretender emergences, mission monuments) through ArgutusCore.annals(
 * String type, String text) — the same write path ArgutusNpcs uses.
 * Without Core, events go to the server log only.
 */
public final class CoreHook implements RetryableHook {

    private final Logger logger;
    private boolean resolved, ok, hardFailed;
    private boolean transientLogged;
    private Object corePlugin;
    private Method annalsMethod;

    public CoreHook(Logger logger) { this.logger = logger; }

    // 1.2.1 (HIGH-1): transient outcomes (plugin absent / not yet
    // enabled) are NEVER latched; only a genuine reflective failure
    // against an enabled target hard-caches.
    private boolean resolve() {
        if (resolved) return ok;
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusCore");
            if (p == null || !p.isEnabled()) {
                if (!transientLogged) { transientLogged = true;
                    logger.info("ArgutusCore not present/enabled yet - Crown chronicle retries at use time (log-only until then)."); }
                return false;
            }
            annalsMethod = p.getClass().getMethod("annals", String.class, String.class);
            corePlugin = p;
            ok = true; resolved = true;
            logger.info("ArgutusCore hooked - Crown events flow into the Annals.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusCore Annals hook failed (" + e.getMessage() + ") - log-only chronicle.");
            ok = false; resolved = true; hardFailed = true;
            return false;
        }
    }

    public boolean available() { return resolve(); }
    @Override public String hookName() { return "ArgutusCore"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return hardFailed; }

    public void annals(String type, String text) {
        if (!resolve()) { logger.info("[Annals:" + type + "] " + text); return; }
        try { annalsMethod.invoke(corePlugin, type, text); }
        catch (ReflectiveOperationException e) { logger.info("[Annals:" + type + "] " + text); }
    }
}
