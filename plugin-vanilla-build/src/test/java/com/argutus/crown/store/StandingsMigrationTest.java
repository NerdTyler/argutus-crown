package com.argutus.crown.store;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * §C13 one-time migration: first server creates shards, second
 * server merges by the MAX/union/first-writer law, the report names
 * every loser, and the stripped crown.yml + marker make a second
 * boot a no-op. Two CrownData/StandingsStore pairs over one shared
 * temp dir stand in for Tyler's two servers.
 */
class StandingsMigrationTest {

    private static final String ARGUTUS = "11111111-1111-1111-1111-111111111111";

    private static CrownData localWithPrestige(double prestige) {
        CrownData d = new CrownData();
        d.prestige.put(ARGUTUS, prestige);
        d.infamy.put(ARGUTUS, 4.0);
        d.leaderHistory.put(ARGUTUS, "leader-uuid");
        d.leaderSince.put(ARGUTUS, 300L);
        d.legitimacyEvents.add(ARGUTUS + "|100|6.0|VICTORY|war won");
        return d;
    }

    @Test
    void firstServerCreatesShardAtRevision1(@TempDir Path shared) {
        StandingsStore store = new StandingsStore(shared.toFile(), Logger.getLogger("t"));
        CrownData local = localWithPrestige(10.0);
        List<String> report = StandingsMigration.run(local, store, line -> {});
        var shard = store.load(ARGUTUS);
        assertNotNull(shard);
        assertEquals(1, shard.revision);
        assertEquals(10.0, shard.prestige, 0.001);
        assertTrue(report.stream().anyMatch(l -> l.contains("decision=CREATED")));
        assertEquals(10.0, local.prestige.get(ARGUTUS), 0.001, "local picture unchanged by creation");
    }

    @Test
    void secondServerMergesMaxAndLogsTheLoser(@TempDir Path shared) {
        StandingsStore hybrid = new StandingsStore(shared.toFile(), Logger.getLogger("t"));
        StandingsMigration.run(localWithPrestige(10.0), hybrid, line -> {});   // hybrid migrates first: prestige 10

        StandingsStore vanilla = new StandingsStore(shared.toFile(), Logger.getLogger("t"));
        CrownData vanillaLocal = localWithPrestige(25.0);                       // vanilla's diverged copy: prestige 25
        List<String> report = new ArrayList<>();
        StandingsMigration.run(vanillaLocal, vanilla, report::add);

        var shard = vanilla.load(ARGUTUS);
        assertEquals(25.0, shard.prestige, 0.001, "MAX wins: 25.0 (vanilla) over 10.0 (hybrid)");
        assertEquals(2, shard.revision, "the merge writes revision+1");
        assertEquals(25.0, vanillaLocal.prestige.get(ARGUTUS), 0.001);
        assertEquals(1, shard.legitimacyEvents.size(), "identical ledger lines dedupe to one");
        assertTrue(report.stream().anyMatch(l -> l.contains("field=prestige") && l.contains("local=25.0")
                        && l.contains("shard=10.0") && l.contains("loser=10.0")),
                "the report must log the losing value (10.0): " + report);
        assertTrue(report.stream().anyMatch(l -> l.contains("decision=MERGED")));
    }

    @Test
    void rerunAgainstOwnShardIsConvergent(@TempDir Path shared) {
        // If a marker were ever lost, re-running the migration against
        // the same values must converge - MAX/union never double-count.
        StandingsStore store = new StandingsStore(shared.toFile(), Logger.getLogger("t"));
        StandingsMigration.run(localWithPrestige(10.0), store, line -> {});
        StandingsMigration.run(localWithPrestige(10.0), store, line -> {});
        var shard = store.load(ARGUTUS);
        assertEquals(10.0, shard.prestige, 0.001);
        assertEquals(1, shard.legitimacyEvents.size());
    }

    @Test
    void migratedSaveStripsGlobalsAndMarkerMakesSecondBootANoOp(@TempDir Path dataDir, @TempDir Path shared) throws Exception {
        CrownData d = localWithPrestige(25.0);
        StandingsStore store = new StandingsStore(shared.toFile(), Logger.getLogger("t"));
        StandingsMigration.run(d, store, line -> {});
        d.standingsMigrated = true;

        CrownStore crownStore = new CrownStore(dataDir.toFile());
        crownStore.save(d);
        String yml = Files.readString(new File(dataDir.toFile(), "crown.yml").toPath());
        assertFalse(yml.contains("prestige"), "global keys are stripped from crown.yml after migration:\n" + yml);
        assertFalse(yml.contains("legitimacyEvents"));
        assertTrue(yml.contains("standingsMigrated: true"), "the persistent marker is written");

        CrownData back = crownStore.load();
        assertTrue(back.standingsMigrated, "second boot reads the marker and never re-runs the migration");
        assertTrue(back.prestige.isEmpty(), "the local file no longer carries standings - the shards do");
        assertEquals(25.0, store.load(ARGUTUS).prestige, 0.001, "the standing itself lives in the shard");
    }

    @Test
    void shardOnlyFactionIsAdoptedByTheOtherServer(@TempDir Path shared) {
        StandingsStore a = new StandingsStore(shared.toFile(), Logger.getLogger("t"));
        StandingsMigration.run(localWithPrestige(10.0), a, line -> {});
        StandingsStore b = new StandingsStore(shared.toFile(), Logger.getLogger("t"));
        CrownData emptyLocal = new CrownData();
        List<String> report = new ArrayList<>();
        StandingsMigration.run(emptyLocal, b, report::add);
        assertEquals(10.0, emptyLocal.prestige.get(ARGUTUS), 0.001);
        assertTrue(report.stream().anyMatch(l -> l.contains("decision=ADOPTED")));
    }

    @Test
    void reportFileIsAppendedWithTimestampedHeader(@TempDir Path dataDir) {
        StandingsMigration.appendReportFile(dataDir.toFile(), List.of("faction=X decision=CREATED"));
        StandingsMigration.appendReportFile(dataDir.toFile(), List.of("faction=Y decision=CREATED"));
        File f = new File(dataDir.toFile(), "shard-migration-report.txt");
        assertTrue(f.exists());
        String text;
        try { text = Files.readString(f.toPath()); } catch (Exception e) { throw new AssertionError(e); }
        assertEquals(2, text.split("standings shard migration").length - 1, "each run appends its own header");
        assertTrue(text.contains("faction=X decision=CREATED") && text.contains("faction=Y decision=CREATED"));
    }
}
