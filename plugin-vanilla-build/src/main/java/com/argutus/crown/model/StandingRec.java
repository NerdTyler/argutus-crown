package com.argutus.crown.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * §C13: one faction's GLOBAL standing — the per-faction shard record
 * that lives in the shared standings directory, one file per faction
 * ({@code standings/<factionId>.yml}), instead of inside the
 * world-local crown.yml. A standing is faction-keyed reputation /
 * leadership state with NO world, chunk or coordinate references:
 * prestige, infamy, war exhaustion, claim chips, the current leader
 * (+ since when), and this faction's slice of the §C4 legitimacy
 * event ledger (legitimacy itself is DERIVED from these lines and
 * nothing else, exactly as before the split).
 *
 * {@code revision} is the shard protocol's optimistic-concurrency
 * counter: every successful write stores {@code diskRevision + 1}
 * (see store/StandingsStore). It is sync metadata, never game state.
 */
public final class StandingRec {
    public String factionId = "";
    public long revision;
    public double prestige;
    public double infamy;
    public double exhaustion;
    public int claimChips;
    public String leader = "";        // leader player uuid string; "" = none recorded
    public long leaderSince = -1;     // epoch day the recorded leader took over; -1 = none
    public final List<String> legitimacyEvents = new ArrayList<>(); // full ledger lines "faction|day|delta|kind|detail"

    public StandingRec() {}

    public StandingRec(String factionId) { this.factionId = factionId; }

    public StandingRec copy() {
        StandingRec r = new StandingRec(factionId);
        r.revision = revision;
        r.prestige = prestige; r.infamy = infamy; r.exhaustion = exhaustion;
        r.claimChips = claimChips;
        r.leader = leader; r.leaderSince = leaderSince;
        r.legitimacyEvents.addAll(legitimacyEvents);
        return r;
    }

    /** Standing equality ignoring the revision counter (sync-baseline comparisons). */
    public boolean sameStanding(StandingRec o) {
        return o != null
                && Double.compare(prestige, o.prestige) == 0
                && Double.compare(infamy, o.infamy) == 0
                && Double.compare(exhaustion, o.exhaustion) == 0
                && claimChips == o.claimChips
                && Objects.equals(leader, o.leader)
                && leaderSince == o.leaderSince
                && legitimacyEvents.equals(o.legitimacyEvents);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("faction", factionId);
        m.put("revision", revision);
        m.put("prestige", prestige);
        m.put("infamy", infamy);
        m.put("exhaustion", exhaustion);
        m.put("claimChips", claimChips);
        m.put("leader", leader);
        m.put("leaderSince", leaderSince);
        m.put("legitimacyEvents", new ArrayList<>(legitimacyEvents));
        return m;
    }

    public static StandingRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("faction") == null) return null;
        StandingRec r = new StandingRec(String.valueOf(m.get("faction")));
        r.revision = SubjectRec.lng(m.get("revision"), 0);
        r.prestige = SubjectRec.dbl(m.get("prestige"), 0);
        r.infamy = SubjectRec.dbl(m.get("infamy"), 0);
        r.exhaustion = SubjectRec.dbl(m.get("exhaustion"), 0);
        r.claimChips = (int) SubjectRec.lng(m.get("claimChips"), 0);
        r.leader = SubjectRec.str(m.get("leader"), "");
        r.leaderSince = SubjectRec.lng(m.get("leaderSince"), -1);
        if (m.get("legitimacyEvents") instanceof List<?> l)
            for (Object e : l) if (e != null) r.legitimacyEvents.add(String.valueOf(e));
        return r;
    }
}
