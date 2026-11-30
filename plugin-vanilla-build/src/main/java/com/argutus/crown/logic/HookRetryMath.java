package com.argutus.crown.logic;

import java.util.Collection;

/**
 * §C10 trace: the pure decision logic of the §C10 interlocks' retry discipline (SPEC preamble law).
 * Audit sweep 1.2.1 (HIGH-1) \u2014 the hook retry driver's decision
 * logic, pure and tested. Copied in semantics from ArgutusNPCs 1.4.2
 * (RetryableHook / HookRetryMath): a TRANSIENT outcome (target plugin
 * absent, or present but not yet enabled, or its manager still null)
 * is NEVER cached; a GENUINE failure (reflective signature problem
 * against an ENABLED target) IS cached and terminal; success is
 * cached and terminal. The driver attempts each PENDING hook until it
 * reaches CONNECTED / FAILED / EXHAUSTED, then cancels itself.
 */
public final class HookRetryMath {

    public enum State { PENDING, CONNECTED, FAILED, EXHAUSTED }

    private HookRetryMath() {}

    public static boolean isDone(State s) { return s != State.PENDING; }

    public static State afterAttempt(boolean connected, boolean hardFailed, int attemptsMade, int maxAttempts) {
        if (connected) return State.CONNECTED;
        if (hardFailed) return State.FAILED;
        if (attemptsMade >= Math.max(1, maxAttempts)) return State.EXHAUSTED;
        return State.PENDING;
    }

    public static boolean attemptDue(State s, long lastAttemptTick, long nowTick, long intervalTicks) {
        if (s != State.PENDING) return false;
        if (lastAttemptTick < 0) return true;
        return nowTick - lastAttemptTick >= Math.max(1, intervalTicks);
    }

    public static boolean allDone(Collection<State> states) {
        for (State s : states) if (!isDone(s)) return false;
        return true;
    }
}
