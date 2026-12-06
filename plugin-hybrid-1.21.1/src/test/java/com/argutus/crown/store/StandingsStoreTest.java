package com.argutus.crown.store;

import com.argutus.crown.model.StandingRec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/** §C13 shard protocol: revision-checked writes, temp+rename, .bak fallback, quarantine. */
class StandingsStoreTest {

    private static StandingsStore store(Path dir) {
        return new StandingsStore(dir.toFile(), Logger.getLogger("test"));
    }

    private static StandingRec rec(String faction, double prestige) {
        StandingRec r = new StandingRec(faction);
        r.prestige = prestige;
        return r;
    }

    @Test
    void writeLoadRoundTripBumpsRevision(@TempDir Path dir) {
        StandingsStore s = store(dir);
        StandingRec r = rec("fac-1", 12.5);
        r.infamy = 4; r.claimChips = 3; r.leader = "leader-uuid"; r.leaderSince = 77;
        r.legitimacyEvents.add("fac-1|100|6.0|VICTORY|war won");
        assertTrue(s.writeChecked(r, 0), "first write expects revision 0 (no shard)");
        assertEquals(1, r.revision);
        StandingRec back = s.load("fac-1");
        assertNotNull(back);
        assertEquals(1, back.revision);
        assertEquals(12.5, back.prestige, 0.001);
        assertEquals(4.0, back.infamy, 0.001);
        assertEquals(3, back.claimChips);
        assertEquals("leader-uuid", back.leader);
        assertEquals(77, back.leaderSince);
        assertEquals(java.util.List.of("fac-1|100|6.0|VICTORY|war won"), back.legitimacyEvents);
        assertFalse(new File(dir.toFile(), "fac-1.yml.tmp").exists(), "temp file must be renamed away");
    }

    @Test
    void staleRevisionIsRefusedAndNewerShardSurvives(@TempDir Path dir) {
        StandingsStore a = store(dir), b = store(dir); // two store instances = the two servers
        assertTrue(a.writeChecked(rec("fac-1", 10), 0));
        StandingRec bView = b.load("fac-1");
        assertTrue(b.writeChecked(rec("fac-1", 25), bView.revision), "fresh writer at rev 1 writes rev 2");
        // A still holds the rev-1 picture: its write must be refused, not overwrite.
        assertFalse(a.writeChecked(rec("fac-1", 99), 1), "stale expected revision must be refused");
        assertEquals(25.0, a.load("fac-1").prestige, 0.001);
        assertEquals(2, a.load("fac-1").revision);
    }

    @Test
    void updateRetriesAgainstFreshestShard(@TempDir Path dir) {
        StandingsStore a = store(dir), b = store(dir);
        a.update("fac-1", disk -> rec("fac-1", 10));
        b.update("fac-1", disk -> { StandingRec r = disk.copy(); r.prestige = 25; return r; });
        // A's update mutator receives the CURRENT disk state, so a
        // merge built on it never replays a stale snapshot.
        StandingRec out = a.update("fac-1", disk -> { StandingRec r = disk.copy(); r.prestige += 5; return r; });
        assertNotNull(out);
        assertEquals(30.0, out.prestige, 0.001);
        assertEquals(3, out.revision);
    }

    @Test
    void corruptShardFallsBackToBak(@TempDir Path dir) throws Exception {
        StandingsStore s = store(dir);
        assertTrue(s.writeChecked(rec("fac-1", 10), 0));
        assertTrue(s.writeChecked(rec("fac-1", 20), 1)); // .bak now holds the rev-1 shard (prestige 10)
        Files.writeString(dir.resolve("fac-1.yml"), "::: not yaml at all [[[\n");
        StandingRec back = s.load("fac-1");
        assertNotNull(back, "the .bak fallback must recover the shard");
        assertEquals(10.0, back.prestige, 0.001);
        assertEquals(1, back.revision);
    }

    @Test
    void loadAllScansShardsOnly(@TempDir Path dir) throws Exception {
        StandingsStore s = store(dir);
        s.writeChecked(rec("fac-1", 1), 0);
        s.writeChecked(rec("fac-2", 2), 0);
        Files.writeString(dir.resolve("fac-3.yml.tmp"), "faction: fac-3\n");
        Files.writeString(dir.resolve("notes.txt"), "hello\n");
        var all = s.loadAll();
        assertEquals(2, all.size());
        assertTrue(all.containsKey("fac-1") && all.containsKey("fac-2"));
    }

    @Test
    void extractApplyRoundTripsThroughCrownData() {
        CrownData d = new CrownData();
        String f = "fac-9";
        d.prestige.put(f, 7.0); d.infamy.put(f, 2.0); d.exhaustion.put(f, 33.0);
        d.claimChips.put(f, 5); d.leaderHistory.put(f, "leader-uuid"); d.leaderSince.put(f, 42L);
        d.addLegitimacyEvent(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000aa"), 1, 1, "X", "other faction");
        d.legitimacyEvents.add(f + "|100|6.0|VICTORY|war won");
        StandingRec r = StandingsStore.extract(d, f);
        assertEquals(7.0, r.prestige, 0.001);
        assertEquals(1, r.legitimacyEvents.size(), "extract takes only this faction's ledger slice");
        CrownData back = new CrownData();
        StandingsStore.apply(back, r);
        assertEquals(7.0, back.prestige.get(f), 0.001);
        assertEquals(33.0, back.exhaustion.get(f), 0.001);
        assertEquals(5, back.claimChips.get(f));
        assertEquals("leader-uuid", back.leaderHistory.get(f));
        assertEquals(42L, back.leaderSince.get(f));
        assertEquals(java.util.List.of(f + "|100|6.0|VICTORY|war won"), back.legitimacyEvents);
    }
}
