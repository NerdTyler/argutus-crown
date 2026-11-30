package com.argutus.crown.logic;

import java.util.HashMap;
import java.util.Map;

/**
 * §C12.11 trace: a Surfaces (interface law) primitive — the shared confirm gate for both legs (§C12.11).
 * The house confirm pattern as one pure state machine (1.2.6 GUI-flow
 * fix, audit S1/L2/L3). Before 1.2.6 Crown had NO confirmation step on
 * either leg: a claims-list row click renounced the claim, a picker
 * click in CHIP mode spent the chip, and every irreversible on the
 * Subject/Unions/Coalition/Charter panels executed on one click.
 *
 * Both legs now share this gate:
 *  - GUI: opening a confirm screen {@link #ask}s; the CONFIRM button
 *    {@link #grant}s (only a fresh ask grants); the re-dispatched
 *    action {@link #takeGrant}s exactly once and only then executes.
 *  - Text: {@link #repeat} is repeat-to-confirm — the first run arms
 *    and refuses with an explanation, a repeat inside the window
 *    executes, a late repeat simply re-arms.
 *
 * Keys are opaque ("<player>|<action>"); the gate holds no Bukkit
 * state and every transition is pinned by ConfirmGateTest.
 */
public final class ConfirmGate {

    private final Map<String, Long> asked = new HashMap<>();
    private final Map<String, Long> granted = new HashMap<>();

    /** Record that a confirmation for {@code key} is being asked. Any earlier grant is void. */
    public void ask(String key, long nowMillis) {
        asked.put(key, nowMillis);
        granted.remove(key);
    }

    /**
     * The player confirmed: true (and a grant is stamped) iff a fresh
     * ask stands. A stale or absent ask grants nothing.
     */
    public boolean grant(String key, long nowMillis, long windowMillis) {
        Long at = asked.remove(key);
        if (at == null || nowMillis - at > windowMillis) return false;
        granted.put(key, nowMillis);
        return true;
    }

    /** The execution pass: true exactly once per grant. */
    public boolean takeGrant(String key) {
        return granted.remove(key) != null;
    }

    /** Abandon any outstanding ask or grant for {@code key} (the Cancel button). */
    public void cancel(String key) {
        asked.remove(key);
        granted.remove(key);
    }

    /** True while a fresh ask stands for {@code key}. */
    public boolean asked(String key, long nowMillis, long windowMillis) {
        Long at = asked.get(key);
        return at != null && nowMillis - at <= windowMillis;
    }

    /**
     * Text-leg repeat-to-confirm: the first call arms and returns
     * false; a repeat within the window disarms and returns true; a
     * repeat after the window re-arms and returns false.
     */
    public boolean repeat(String key, long nowMillis, long windowMillis) {
        Long at = asked.remove(key);
        if (at != null && nowMillis - at <= windowMillis) return true;
        asked.put(key, nowMillis);
        return false;
    }
}
