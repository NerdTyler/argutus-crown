package com.argutus.crown.logic;

import com.argutus.crown.model.StandingRec;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** §C13 merge law: MAX migration semantics, ledger union/dedupe, leader first-writer, runtime delta merge. */
class StandingMergeTest {

    private static StandingRec rec(String faction, double prestige, String... events) {
        StandingRec r = new StandingRec(faction);
        r.prestige = prestige;
        r.legitimacyEvents.addAll(List.of(events));
        return r;
    }

    @Test
    void migrationTakesMaxOfNumericStandings() {
        StandingRec local = rec("F", 10.0);
        local.infamy = 3; local.exhaustion = 40; local.claimChips = 1;
        StandingRec shard = rec("F", 25.0);
        shard.infamy = 9; shard.exhaustion = 12; shard.claimChips = 4;
        List<String> report = new ArrayList<>();
        StandingRec out = StandingMerge.mergeMigration(local, shard, report);
        assertEquals(25.0, out.prestige, 0.001);   // the live case: vanilla 25 beats hybrid 10
        assertEquals(9.0, out.infamy, 0.001);
        assertEquals(40.0, out.exhaustion, 0.001);
        assertEquals(4, out.claimChips);
        // Every decision is reported with both values, the winner and the loser.
        assertTrue(report.stream().anyMatch(l -> l.contains("field=prestige") && l.contains("local=10.0")
                && l.contains("shard=25.0") && l.contains("rule=MAX") && l.contains("loser=10.0")),
                "prestige decision must name both sides, the rule, and the losing value: " + report);
    }

    @Test
    void migrationUnionsLegitimacyEventsWithDedupe() {
        String shared = "F|100|6.0|VICTORY|war won";
        StandingRec local = rec("F", 0, shared, "F|101|-4.0|PRETENDER|a rival");
        StandingRec shard = rec("F", 0, shared, "F|102|1.0|REIGN|a quiet week");
        StandingRec out = StandingMerge.mergeMigration(local, shard, new ArrayList<>());
        assertEquals(3, out.legitimacyEvents.size(), "the shared line must survive exactly once");
        assertEquals(1, out.legitimacyEvents.stream().filter(shared::equals).count());
        assertTrue(out.legitimacyEvents.contains("F|101|-4.0|PRETENDER|a rival"));
        assertTrue(out.legitimacyEvents.contains("F|102|1.0|REIGN|a quiet week"));
    }

    @Test
    void migrationLeaderConflictKeepsShardPairWhole() {
        StandingRec local = rec("F", 0);
        local.leader = "player-local"; local.leaderSince = 500;
        StandingRec shard = rec("F", 0);
        shard.leader = "player-shard"; shard.leaderSince = 400;
        List<String> report = new ArrayList<>();
        StandingRec out = StandingMerge.mergeMigration(local, shard, report);
        assertEquals("player-shard", out.leader, "non-numeric conflict: first writer (the shard) wins");
        assertEquals(400, out.leaderSince, "the leader pair never splits - the shard's day travels with it");
        assertTrue(report.stream().anyMatch(l -> l.contains("field=leader") && l.contains("loser=local(player-local)")));
    }

    @Test
    void migrationLeaderFillsFromLocalWhenShardHasNone() {
        StandingRec local = rec("F", 0);
        local.leader = "player-local"; local.leaderSince = 500;
        StandingRec shard = rec("F", 0);
        StandingRec out = StandingMerge.mergeMigration(local, shard, new ArrayList<>());
        assertEquals("player-local", out.leader);
        assertEquals(500, out.leaderSince);
    }

    @Test
    void deltaMergeAddsLocalGainOntoNewerShard() {
        // Baseline: both servers saw prestige 10. The OTHER server then
        // gained +15 (shard now 25); THIS server gained +5 locally (15).
        // The flush must land 30 - neither overwrite (15 or 25) nor lose a gain.
        StandingRec baseline = rec("F", 10.0);
        StandingRec shardNow = rec("F", 25.0);
        StandingRec localNow = rec("F", 15.0);
        StandingRec out = StandingMerge.applyDelta(shardNow, baseline, localNow);
        assertEquals(30.0, out.prestige, 0.001);
    }

    @Test
    void deltaMergeAppendsOnlyFreshLedgerLines() {
        String old = "F|100|6.0|VICTORY|war won";
        StandingRec baseline = rec("F", 0, old);
        StandingRec shardNow = rec("F", 0, old, "F|105|3.0|FAITH|sanctioned");
        StandingRec localNow = rec("F", 0, old, "F|106|-2.0|DEFEAT|a lost war");
        StandingRec out = StandingMerge.applyDelta(shardNow, baseline, localNow);
        assertEquals(3, out.legitimacyEvents.size());
        assertTrue(out.legitimacyEvents.contains("F|105|3.0|FAITH|sanctioned"), "the other server's line survives");
        assertTrue(out.legitimacyEvents.contains("F|106|-2.0|DEFEAT|a lost war"), "this server's fresh line lands");
    }

    @Test
    void deltaMergeLeaderMovesOnlyOnLocalSuccession() {
        StandingRec baseline = rec("F", 0);
        baseline.leader = "old-leader"; baseline.leaderSince = 100;
        StandingRec shardNow = rec("F", 0);
        shardNow.leader = "old-leader"; shardNow.leaderSince = 100;
        // No local succession: shard pair stands even if local is stale.
        assertEquals("old-leader", StandingMerge.applyDelta(shardNow, baseline, baseline.copy()).leader);
        // A local succession at a later day moves the pair.
        StandingRec localNow = baseline.copy();
        localNow.leader = "new-leader"; localNow.leaderSince = 120;
        StandingRec out = StandingMerge.applyDelta(shardNow, baseline, localNow);
        assertEquals("new-leader", out.leader);
        assertEquals(120, out.leaderSince);
        // But a shard succession at a LATER day is never rolled back by ours.
        StandingRec shardLater = rec("F", 0);
        shardLater.leader = "other-leader"; shardLater.leaderSince = 130;
        assertEquals("other-leader", StandingMerge.applyDelta(shardLater, baseline, localNow).leader);
    }

    @Test
    void deltaMergeNeverDrivesStandingsNegative() {
        StandingRec baseline = rec("F", 0);
        baseline.infamy = 10; baseline.exhaustion = 10; baseline.claimChips = 2;
        StandingRec shardNow = rec("F", 0);
        shardNow.infamy = 1; shardNow.exhaustion = 1; shardNow.claimChips = 0;
        StandingRec localNow = rec("F", 0); // this server decayed/spent everything locally
        StandingRec out = StandingMerge.applyDelta(shardNow, baseline, localNow);
        assertEquals(0.0, out.infamy, 0.001);
        assertEquals(0.0, out.exhaustion, 0.001);
        assertEquals(0, out.claimChips);
    }
}
