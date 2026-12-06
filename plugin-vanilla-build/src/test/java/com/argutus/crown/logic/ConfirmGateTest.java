package com.argutus.crown.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 1.2.6 GUI-flow fix pins: the confirm state machine both legs share.
 * The GUI renounce (L2) and chip spend (L3) execute only through a
 * grant taken exactly once; the text leg's irreversibles execute
 * only on a fresh repeat.
 */
class ConfirmGateTest {

    private static final long W = 300_000L; // the GUI confirm window

    @Test void grantRequiresAFreshAsk() {
        ConfirmGate g = new ConfirmGate();
        assertFalse(g.grant("k", 1_000, W));
        assertFalse(g.takeGrant("k"));
        g.ask("k", 1_000);
        assertFalse(g.grant("k", 1_000 + W + 1, W), "a stale ask grants nothing");
        assertFalse(g.takeGrant("k"));
    }

    @Test void askGrantTakeGrantExecutesExactlyOnce() {
        ConfirmGate g = new ConfirmGate();
        g.ask("k", 5_000);
        assertTrue(g.asked("k", 6_000, W));
        assertTrue(g.grant("k", 6_000, W));
        assertTrue(g.takeGrant("k"), "the confirmed dispatch may execute");
        assertFalse(g.takeGrant("k"), "…but only once");
        assertFalse(g.grant("k", 7_000, W), "the ask was consumed by the grant");
    }

    @Test void renounceConfirmShape() {
        // The L2 flow end to end: row click asks, CONFIRM grants,
        // the re-dispatched renounce takes the grant and executes.
        ConfirmGate g = new ConfirmGate();
        String key = "player|claimrenounce:claim-7";
        assertFalse(g.takeGrant(key), "an unconfirmed renounce never executes");
        g.ask(key, 10_000);
        assertTrue(g.grant(key, 11_000, W));
        assertTrue(g.takeGrant(key));
    }

    @Test void chipConfirmShape() {
        // The L3 flow end to end: the CHIP picker click asks; only the
        // confirm screen's grant lets spendChip run.
        ConfirmGate g = new ConfirmGate();
        String key = "player|target:target-uuid";
        assertFalse(g.takeGrant(key), "a bare picker click spends nothing");
        g.ask(key, 20_000);
        assertTrue(g.grant(key, 20_500, W));
        assertTrue(g.takeGrant(key));
    }

    @Test void cancelVoidsAskAndGrant() {
        ConfirmGate g = new ConfirmGate();
        g.ask("k", 1_000);
        g.cancel("k");
        assertFalse(g.grant("k", 1_100, W));
        g.ask("k", 2_000);
        assertTrue(g.grant("k", 2_100, W));
        g.cancel("k");
        assertFalse(g.takeGrant("k"), "a cancelled confirm executes nothing");
    }

    @Test void aFreshAskVoidsAnEarlierGrant() {
        ConfirmGate g = new ConfirmGate();
        g.ask("k", 1_000);
        assertTrue(g.grant("k", 1_100, W));
        g.ask("k", 1_200); // a new ask supersedes the untaken grant
        assertFalse(g.takeGrant("k"));
    }

    @Test void repeatArmsThenConfirmsWithinTheWindow() {
        ConfirmGate g = new ConfirmGate();
        long w = 30_000L; // the text leg's window
        assertFalse(g.repeat("r", 1_000, w), "first run arms only");
        assertTrue(g.repeat("r", 1_000 + w, w), "a repeat at the window edge confirms");
        assertFalse(g.repeat("r", 2_000, w), "after execution the next run arms afresh");
    }

    @Test void repeatAfterTheWindowRearms() {
        ConfirmGate g = new ConfirmGate();
        long w = 30_000L;
        assertFalse(g.repeat("r", 1_000, w));
        assertFalse(g.repeat("r", 1_000 + w + 1, w), "a late repeat does not confirm — it re-arms");
        assertTrue(g.repeat("r", 1_000 + w + 2, w), "…and the next quick repeat confirms");
    }

    @Test void keysAreIndependent() {
        ConfirmGate g = new ConfirmGate();
        g.ask("a", 1_000);
        assertFalse(g.grant("b", 1_100, W));
        assertTrue(g.grant("a", 1_100, W));
        assertFalse(g.repeat("b", 1_200, W));
    }
}
