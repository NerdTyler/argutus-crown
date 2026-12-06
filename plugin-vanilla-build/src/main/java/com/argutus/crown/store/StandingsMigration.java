package com.argutus.crown.store;

import com.argutus.crown.logic.StandingMerge;
import com.argutus.crown.model.StandingRec;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * §C13 one-time migration: a server's local crown.yml globals meet
 * the shared standings shards. Runs at first enable when the local
 * file still carries global fields and no migration marker stands
 * (the marker is CrownData.standingsMigrated, persisted in the
 * stripped crown.yml — a second boot sees it and this class never
 * runs again; if the marker were ever lost, the merge below is
 * itself idempotent: MAX/union against the shards converges to the
 * same state and never double-counts).
 *
 * Per faction: no shard yet → the local record becomes the shard at
 * revision 1 (CREATED). Shard exists (the other server migrated
 * first) → StandingMerge.mergeMigration decides field by field
 * (MAX for numerics, union/dedupe for the ledger, first-writer for
 * the leader pair) and the merged record is written back at
 * revision+1. Factions that exist ONLY in shards are adopted into
 * the local in-memory picture untouched.
 *
 * EVERY decision is reported — both values, the rule, the winner
 * and the loser — to the server log AND appended to
 * shard-migration-report.txt in the plugin data dir under a
 * timestamped header. The caller (CrownManager) makes the
 * crown.yml.bak-<timestamp>-preshard copy BEFORE calling run():
 * the local evidence is preserved before anything is stripped.
 */
public final class StandingsMigration {
    private StandingsMigration() {}

    /** True when the local data still carries any global standing worth migrating. */
    public static boolean hasGlobals(CrownData d) {
        return !StandingsStore.factionIdsOf(d).isEmpty();
    }

    /**
     * Migrate {@code local}'s globals into {@code store}'s shards,
     * folding the merged results back into {@code local}. Returns the
     * full decision report (also sent line by line to {@code log}).
     */
    public static List<String> run(CrownData local, StandingsStore store, Consumer<String> log) {
        List<String> report = new ArrayList<>();
        Set<String> localIds = StandingsStore.factionIdsOf(local);
        Map<String, StandingRec> shards = store.loadAll();
        Set<String> all = new LinkedHashSet<>();
        all.addAll(localIds);
        all.addAll(shards.keySet());

        for (String id : all) {
            StandingRec shard = shards.get(id);
            if (!localIds.contains(id)) {
                // Shard-only faction: adopt as-is, nothing decided.
                StandingsStore.apply(local, shard);
                report.add("faction=" + id + " decision=ADOPTED shard-only faction"
                        + " (revision " + shard.revision + ") - no local record existed");
                continue;
            }
            StandingRec localRec = StandingsStore.extract(local, id);
            if (shard == null) {
                StandingRec written = store.update(id, disk -> localRec.copy());
                if (written != null) {
                    StandingsStore.apply(local, written);
                    report.add("faction=" + id + " decision=CREATED shard revision=" + written.revision
                            + " from local values prestige=" + localRec.prestige + " infamy=" + localRec.infamy
                            + " exhaustion=" + localRec.exhaustion + " claimChips=" + localRec.claimChips
                            + " leader=" + (localRec.leader.isEmpty() ? "(none)" : localRec.leader)
                            + " legitimacyEvents=" + localRec.legitimacyEvents.size());
                } else {
                    report.add("faction=" + id + " decision=CREATE_FAILED shard write refused twice;"
                            + " local values kept in memory, migration will retry via the runtime flush");
                }
                continue;
            }
            // Both sides hold this faction: the merge law decides.
            List<String> decisions = new ArrayList<>();
            StandingRec merged = StandingMerge.mergeMigration(localRec, shard, decisions);
            report.addAll(decisions);
            StandingRec written = store.update(id, disk -> StandingMerge.mergeMigration(localRec, disk, new ArrayList<>()));
            if (written != null) {
                StandingsStore.apply(local, written);
                report.add("faction=" + id + " decision=MERGED shard revision " + shard.revision
                        + " -> " + written.revision + " (local prestige=" + localRec.prestige
                        + ", shard prestige=" + shard.prestige + ", winner prestige=" + written.prestige + ")");
            } else {
                report.add("faction=" + id + " decision=MERGE_FAILED shard write refused twice;"
                        + " local values kept in memory, migration will retry via the runtime flush");
            }
            // The pre-computed `merged` documents the decision against
            // the shard as first read; `written` re-merged against the
            // freshest disk state inside update() and is authoritative.
            if (written != null && !written.sameStanding(merged)) {
                report.add("faction=" + id + " note=shard changed during migration;"
                        + " merge re-run against the newest shard inside the write");
            }
        }
        for (String line : report) log.accept(line);
        return report;
    }

    /** Append the report to shard-migration-report.txt under a timestamped header. */
    public static void appendReportFile(File dataFolder, List<String> report) {
        File f = new File(dataFolder, "shard-migration-report.txt");
        List<String> lines = new ArrayList<>();
        lines.add("=== ArgutusCrown standings shard migration — "
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")) + " ===");
        lines.addAll(report);
        lines.add("");
        try {
            Files.write(f.toPath(), lines, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            // The log copy already went out; a failed file append must not fail enable.
            System.err.println("ArgutusCrown: could not append shard migration report: " + e.getMessage());
        }
    }
}
