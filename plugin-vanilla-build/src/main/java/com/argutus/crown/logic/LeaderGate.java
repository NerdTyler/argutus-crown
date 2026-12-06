package com.argutus.crown.logic;

import java.util.UUID;

/**
 * §C12.11 trace: a Surfaces (interface law) primitive — the one leader gate both legs share (§C12.11).
 * The leader gate, as one pure predicate both /crown surfaces share
 * (INTERFACE LAW parity fix, 1.2.2). Before 1.2.2 the text command
 * enforced leadership with its own check while four GUI click handlers
 * (proposal accept/decline, claim renounce, coalition join, pretender
 * funding) checked nothing — any faction member could commit the
 * faction or spend its treasury from the GUI. The rule now lives here:
 * CrownManager.isLeader delegates to this predicate, the command's
 * requireLeader rides on it, and the manager's actor-aware action
 * overloads refuse non-leaders with REFUSAL — the same sentence the
 * text leg has always used.
 */
public final class LeaderGate {

    /** The refusal both legs return verbatim (the command prefixes its usual tag). */
    public static final String REFUSAL = "Only your faction leader can do that.";

    private LeaderGate() {}

    /** True only when the acting player IS the faction's recorded leader. */
    public static boolean isLeader(UUID factionLeader, UUID player) {
        return factionLeader != null && player != null && factionLeader.equals(player);
    }
}
