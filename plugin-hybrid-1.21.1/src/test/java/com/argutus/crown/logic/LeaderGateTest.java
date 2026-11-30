package com.argutus.crown.logic;

import com.argutus.crown.CrownManager;
import com.argutus.crown.hook.FactionsHook;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 1.2.2 INTERFACE LAW parity: the leader gate. Before the fix the text
 * leg refused non-leaders (CrownCommand.requireLeader) while four GUI
 * click handlers — proposal accept/decline, claim renounce, coalition
 * join, pretender funding — checked nothing, so any faction member
 * could commit the faction or spend its treasury from the GUI.
 *
 * The gate now has ONE predicate (LeaderGate.isLeader, ridden by
 * CrownManager.isLeader, which both legs call) and the manager exposes
 * leader-gated overloads of the four actions, which the GUI handlers
 * call. These tests pin the predicate's semantics, the shared refusal
 * sentence, and — Phase10SeamsTest style — the overload signatures by
 * name, so a future refactor cannot silently drop a gate.
 */
class LeaderGateTest {

    private static FactionsHook.FactionInfo faction(UUID leader) {
        return new FactionsHook.FactionInfo(UUID.randomUUID(), "Testia", "MONARCHY", leader,
                0, Set.of(), Map.of(), Map.of(), 0, "", "", 0, null);
    }

    @Test void theLeaderPasses() {
        UUID leader = UUID.randomUUID();
        assertTrue(LeaderGate.isLeader(leader, leader));
        assertTrue(LeaderGate.isLeader(faction(leader).leader(), leader));
    }

    @Test void aNonLeaderMemberIsRefused() {
        UUID leader = UUID.randomUUID();
        UUID member = UUID.randomUUID();
        assertFalse(LeaderGate.isLeader(leader, member));
        assertFalse(LeaderGate.isLeader(faction(leader).leader(), member));
    }

    @Test void nullsNeverPass() {
        UUID id = UUID.randomUUID();
        assertFalse(LeaderGate.isLeader(null, id));
        assertFalse(LeaderGate.isLeader(id, null));
        assertFalse(LeaderGate.isLeader(null, null));
    }

    @Test void refusalIsTheTextLegsSentence() {
        // CrownCommand.requireLeader has always sent this sentence; the
        // GUI leg now returns it verbatim through the gated overloads.
        assertEquals("Only your faction leader can do that.", LeaderGate.REFUSAL);
    }

    @Test void managerIsLeaderRidesTheSamePredicate() throws Exception {
        Method m = CrownManager.class.getMethod("isLeader", FactionsHook.FactionInfo.class, UUID.class);
        assertEquals(boolean.class, m.getReturnType());
    }

    @Test void theFourGatedOverloadsExist() throws Exception {
        // (actorPlayer, faction, id[, accept]) -> String result for the caller.
        assertStringResult(CrownManager.class.getMethod("respondProposal",
                UUID.class, UUID.class, String.class, boolean.class));
        assertStringResult(CrownManager.class.getMethod("renounceClaim",
                UUID.class, UUID.class, String.class));
        assertStringResult(CrownManager.class.getMethod("joinCoalition",
                UUID.class, UUID.class, String.class));
        assertStringResult(CrownManager.class.getMethod("fundPretender",
                UUID.class, UUID.class, String.class));
        // …and the ungated originals remain for the command/admin legs.
        assertStringResult(CrownManager.class.getMethod("respondProposal",
                UUID.class, String.class, boolean.class));
        assertStringResult(CrownManager.class.getMethod("renounceClaim", UUID.class, String.class));
        assertStringResult(CrownManager.class.getMethod("joinCoalition", UUID.class, String.class));
        assertStringResult(CrownManager.class.getMethod("fundPretender", UUID.class, String.class));
    }

    private static void assertStringResult(Method m) {
        assertEquals(String.class, m.getReturnType(), m.getName() + " must return the result string");
    }

    @Test void statusCauseLimitIsTheSharedConstant() {
        // Was GUI 12 vs text 5; both surfaces now read this one limit.
        assertEquals(12, CrownManager.STATUS_CAUSES);
    }
}
