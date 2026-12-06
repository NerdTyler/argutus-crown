package com.argutus.crown.hook;

/**
 * §C10 trace: the hook contract behind the §C10 interlocks' install-order independence (SPEC preamble law).
 * Audit sweep 1.2.1 (HIGH-1) \u2014 the contract the hook retry driver
 * drives, copied in semantics from ArgutusNPCs 1.4.2: transients
 * (target absent / not enabled / manager null) are NEVER cached;
 * genuine reflective failures against an enabled target ARE cached
 * and terminal; success is cached and terminal. attemptConnect() is
 * the hook's existing available(); isConnected()/isHardFailed() read
 * the cached state WITHOUT triggering a new attempt.
 */
public interface RetryableHook {
    String hookName();
    boolean attemptConnect();
    boolean isConnected();
    boolean isHardFailed();
}
