package com.argutus.crown.store;

import com.argutus.crown.model.StandingRec;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.logging.Logger;

/**
 * §C13: the shared standings store — one YAML shard per faction in a
 * SHARED directory (config {@code standings.shared-dir}, resolved
 * against the server data root exactly like Faith's
 * {@code registry.shared-dir}, so both servers' containers see the
 * same files through the shared mount). Shard layout:
 * {@code <sharedDir>/<factionId>.yml} plus a {@code .bak} sibling
 * holding the previous revision of the shard.
 *
 * Write protocol (the §F15/§J15 shard pattern, narrowed to what the
 * task of record specifies): read the existing shard → compare its
 * revision with the caller's expected revision → on match, copy the
 * old shard to {@code .bak} and write revision+1 through a temp file
 * + atomic rename. A mismatch is a REFUSAL (the caller reloads,
 * re-merges, retries once) — a stale snapshot never silently
 * overwrites the other server's newer shard. A shard that fails to
 * parse falls back to its {@code .bak}; if both fail, the corrupt
 * file is quarantined aside (never overwritten, never half-parsed)
 * and the faction reads as absent.
 */
public final class StandingsStore {
    private final File dir;
    private final Logger log;

    public StandingsStore(File sharedDir, Logger log) {
        this.dir = sharedDir;
        this.log = log;
    }

    public File dir() { return dir; }

    static String safe(String id) { return id.replaceAll("[^A-Za-z0-9._-]", "_"); }

    public File shardFile(String factionId) { return new File(dir, safe(factionId) + ".yml"); }

    private File bakFile(String factionId) { return new File(dir, safe(factionId) + ".yml.bak"); }

    /** Load one faction's shard, or null when no (readable) shard exists. */
    public StandingRec load(String factionId) {
        File f = shardFile(factionId);
        if (!f.exists()) return null;
        StandingRec r = tryRead(f);
        if (r != null) return r;
        File bak = bakFile(factionId);
        if (bak.exists()) {
            StandingRec b = tryRead(bak);
            if (b != null) {
                warn("Standings shard " + f.getName() + " unreadable - recovered from .bak (revision " + b.revision + ").");
                return b;
            }
        }
        quarantine(f);
        warn("Standings shard " + f.getName() + " corrupt and its .bak unusable - quarantined; faction reads as absent.");
        return null;
    }

    private StandingRec tryRead(File f) {
        try {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
            Map<String, Object> m = new LinkedHashMap<>();
            for (String k : y.getKeys(false)) m.put(k, y.get(k));
            if (m.isEmpty()) return null;
            return StandingRec.fromMap(m);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Every readable shard, keyed by faction id (directory scan; .bak/.tmp never enumerate). */
    public Map<String, StandingRec> loadAll() {
        Map<String, StandingRec> out = new LinkedHashMap<>();
        File[] fs = dir.listFiles((d, n) -> n.endsWith(".yml"));
        if (fs == null) return out;
        java.util.Arrays.sort(fs, java.util.Comparator.comparing(File::getName));
        for (File f : fs) {
            String id = f.getName().substring(0, f.getName().length() - ".yml".length());
            StandingRec r = load(id);
            if (r != null) out.put(r.factionId, r);
        }
        return out;
    }

    /**
     * Revision-checked write. Returns true only when the shard on
     * disk carried exactly {@code expectedRevision} (0 = no shard
     * yet) and the new record was written at revision+1. The
     * previous shard content is preserved as {@code .bak} first.
     */
    public synchronized boolean writeChecked(StandingRec rec, long expectedRevision) {
        StandingRec disk = load(rec.factionId);
        long diskRev = disk == null ? 0 : disk.revision;
        if (diskRev != expectedRevision) return false;
        rec.revision = diskRev + 1;
        try {
            dir.mkdirs();
            File f = shardFile(rec.factionId);
            if (f.exists()) Files.copy(f.toPath(), bakFile(rec.factionId).toPath(),
                    StandardCopyOption.REPLACE_EXISTING);
            YamlConfiguration y = new YamlConfiguration();
            for (Map.Entry<String, Object> e : rec.toMap().entrySet()) y.set(e.getKey(), e.getValue());
            File tmp = new File(dir, f.getName() + ".tmp");
            y.save(tmp);
            try {
                Files.move(tmp.toPath(), f.toPath(),
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException e) {
            warn("Standings shard write failed for " + rec.factionId + ": " + e.getMessage());
            return false;
        }
    }

    /**
     * Read-fresh → merge/mutate → revision-checked write, retrying
     * ONCE on a revision race (the other server wrote between our
     * read and write). The mutator receives the CURRENT disk state
     * (an empty record at revision 0 when no shard exists) on each
     * attempt, so a retry re-merges against the newest shard rather
     * than replaying a stale result. Returns the record as written,
     * or null when both attempts lost the race / the write failed —
     * the caller's in-memory state is then left untouched and the
     * next flush retries.
     */
    public StandingRec update(String factionId, Function<StandingRec, StandingRec> merge) {
        for (int attempt = 0; attempt < 2; attempt++) {
            StandingRec disk = load(factionId);
            StandingRec base = disk == null ? new StandingRec(factionId) : disk.copy();
            long expected = base.revision;
            StandingRec merged = merge.apply(base);
            if (merged == null) return null;
            merged.factionId = factionId;
            if (writeChecked(merged, expected)) return merged;
        }
        warn("Standings shard update for " + factionId + " lost the revision race twice; will retry on next flush.");
        return null;
    }

    private void quarantine(File f) {
        try {
            Files.move(f.toPath(), new File(dir, f.getName() + ".corrupt-" + System.currentTimeMillis()).toPath(),
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {}
    }

    private void warn(String msg) { if (log != null) log.warning(msg); }

    // ------------------------------------------------ CrownData <-> shard

    /** Extract one faction's global standing out of the in-memory CrownData. */
    public static StandingRec extract(CrownData d, String factionId) {
        StandingRec r = new StandingRec(factionId);
        r.prestige = d.prestige.getOrDefault(factionId, 0.0);
        r.infamy = d.infamy.getOrDefault(factionId, 0.0);
        r.exhaustion = d.exhaustion.getOrDefault(factionId, 0.0);
        r.claimChips = d.claimChips.getOrDefault(factionId, 0);
        r.leader = d.leaderHistory.getOrDefault(factionId, "");
        r.leaderSince = d.leaderSince.getOrDefault(factionId, -1L);
        String prefix = factionId + "|";
        for (String line : d.legitimacyEvents) if (line.startsWith(prefix)) r.legitimacyEvents.add(line);
        return r;
    }

    /** Write one faction's shard standing back into the in-memory CrownData (replacing its slice). */
    public static void apply(CrownData d, StandingRec r) {
        d.prestige.put(r.factionId, r.prestige);
        d.infamy.put(r.factionId, r.infamy);
        d.exhaustion.put(r.factionId, r.exhaustion);
        d.claimChips.put(r.factionId, r.claimChips);
        if (r.leader != null && !r.leader.isEmpty()) d.leaderHistory.put(r.factionId, r.leader);
        if (r.leaderSince >= 0) d.leaderSince.put(r.factionId, r.leaderSince);
        String prefix = r.factionId + "|";
        d.legitimacyEvents.removeIf(l -> l.startsWith(prefix));
        d.legitimacyEvents.addAll(r.legitimacyEvents);
    }

    /** Every faction id that carries any global standing in this CrownData. */
    public static java.util.Set<String> factionIdsOf(CrownData d) {
        java.util.Set<String> ids = new java.util.LinkedHashSet<>();
        ids.addAll(d.prestige.keySet());
        ids.addAll(d.infamy.keySet());
        ids.addAll(d.exhaustion.keySet());
        ids.addAll(d.claimChips.keySet());
        ids.addAll(d.leaderHistory.keySet());
        ids.addAll(d.leaderSince.keySet());
        for (String line : d.legitimacyEvents) {
            int bar = line.indexOf('|');
            if (bar > 0) ids.add(line.substring(0, bar));
        }
        return ids;
    }
}
