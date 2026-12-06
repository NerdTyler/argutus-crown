package com.argutus.crown.logic;

import com.argutus.crown.model.StandingRec;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * §C13 merge law for global standings — pure, no I/O, so the rules
 * that decide cross-server conflicts are unit-pinned here.
 *
 * Two merge modes exist, and they are NOT the same:
 *
 * 1. MIGRATION merge (one-time, when a server's local crown.yml
 *    globals meet an existing shard written by the other server):
 *    standings are reputation, not currency — there is no
 *    double-spend to prevent, so every numeric standing takes the
 *    MAX of the two sides (the higher observed standing is the one
 *    the world has seen). The legitimacy ledger is append-only:
 *    union of both sides' lines, de-duplicated by the full line
 *    (faction|day|delta|kind|detail is the event's identity). The
 *    leader pair (leader + leaderSince) is non-numeric: on conflict
 *    the SHARD's pair wins (first writer), so the pair never splits.
 *    Every field decision is reported: both values, the rule, the
 *    winner and the loser.
 *
 * 2. RUNTIME merge (every flush after migration): delta-based.
 *    Each server remembers the shard state it last saw (its
 *    baseline). Its local change since baseline is a DELTA, applied
 *    onto the shard's CURRENT state — so prestige paid in on the
 *    other server since baseline is never overwritten by this
 *    server's stale snapshot, and simultaneous gains on both
 *    servers add instead of clobbering. New ledger lines (present
 *    locally, absent from baseline) are appended onto the shard's
 *    lines with the same union/dedupe. The leader pair moves only
 *    when THIS server observed a succession the shard has not
 *    already recorded with an equal-or-later leaderSince.
 */
public final class StandingMerge {
    private StandingMerge() {}

    /** Ledger cap per faction (mirrors CrownData's global 4000-line cap, now per shard). */
    public static final int MAX_EVENTS = 4000;

    /** Union of two ledger line lists, first-seen order, exact-line dedupe, capped. */
    public static List<String> unionEvents(List<String> first, List<String> second) {
        LinkedHashSet<String> set = new LinkedHashSet<>(first);
        set.addAll(second);
        List<String> out = new ArrayList<>(set);
        while (out.size() > MAX_EVENTS) out.remove(0);
        return out;
    }

    // ---------------------------------------------------------- migration

    /**
     * Merge a migrating server's local standing into the existing
     * shard standing. Returns the merged record (revision carried
     * from the shard; the store bumps it on write). Every field
     * decision is appended to {@code report} as one line naming the
     * faction, field, local value, shard value, rule, winner, loser.
     */
    public static StandingRec mergeMigration(StandingRec local, StandingRec shard, List<String> report) {
        StandingRec out = shard.copy();
        String f = shard.factionId;
        out.prestige = maxField(report, f, "prestige", local.prestige, shard.prestige);
        out.infamy = maxField(report, f, "infamy", local.infamy, shard.infamy);
        out.exhaustion = maxField(report, f, "exhaustion", local.exhaustion, shard.exhaustion);
        out.claimChips = (int) maxField(report, f, "claimChips", local.claimChips, shard.claimChips);

        int before = shard.legitimacyEvents.size();
        List<String> union = unionEvents(shard.legitimacyEvents, local.legitimacyEvents);
        out.legitimacyEvents.clear();
        out.legitimacyEvents.addAll(union);
        int added = union.size() - before;
        report.add("faction=" + f + " field=legitimacyEvents local=" + local.legitimacyEvents.size()
                + " shard=" + before + " rule=UNION_DEDUPE winner=union(" + union.size()
                + ") loser=" + (local.legitimacyEvents.size() - added) + " duplicate line(s) dropped");

        // The leader pair is non-numeric: a real conflict keeps the
        // shard's (first writer's) pair whole; an empty side is not a
        // conflict — the side that HAS a leader supplies it.
        if (local.leader == null || local.leader.isEmpty() || local.leader.equals(shard.leader)) {
            if (local.leader != null && local.leader.equals(shard.leader))
                out.leaderSince = Math.max(local.leaderSince, shard.leaderSince);
            report.add("faction=" + f + " field=leader local=" + orNone(local.leader)
                    + " shard=" + orNone(shard.leader) + " rule=NO_CONFLICT winner=shard("
                    + orNone(out.leader) + ") loser=none");
        } else if (shard.leader == null || shard.leader.isEmpty()) {
            out.leader = local.leader;
            out.leaderSince = local.leaderSince;
            report.add("faction=" + f + " field=leader local=" + local.leader
                    + " shard=(none) rule=NO_CONFLICT winner=local(" + local.leader
                    + ") loser=none");
        } else {
            report.add("faction=" + f + " field=leader local=" + local.leader
                    + " (since day " + local.leaderSince + ") shard=" + shard.leader
                    + " (since day " + shard.leaderSince + ") rule=NON_NUMERIC_FIRST_WRITER"
                    + " winner=shard(" + shard.leader + ") loser=local(" + local.leader + ")");
        }
        return out;
    }

    private static double maxField(List<String> report, String faction, String field, double local, double shard) {
        double winner = Math.max(local, shard);
        String winnerSide = local > shard ? "local" : "shard";
        double loser = Math.min(local, shard);
        report.add("faction=" + faction + " field=" + field + " local=" + local + " shard=" + shard
                + " rule=MAX winner=" + winnerSide + "(" + winner + ") loser=" + loser);
        return winner;
    }

    private static String orNone(String s) { return s == null || s.isEmpty() ? "(none)" : s; }

    // ---------------------------------------------------------- runtime

    /**
     * Delta-merge this server's current local standing onto the
     * shard's current state, given the baseline this server last
     * synced. Returns the merged record (revision carried from the
     * shard; the store bumps it on write).
     */
    public static StandingRec applyDelta(StandingRec shardNow, StandingRec baseline, StandingRec localNow) {
        StandingRec out = shardNow.copy();
        out.prestige = shardNow.prestige + (localNow.prestige - baseline.prestige);
        out.infamy = Math.max(0, shardNow.infamy + (localNow.infamy - baseline.infamy));
        out.exhaustion = Math.max(0, shardNow.exhaustion + (localNow.exhaustion - baseline.exhaustion));
        out.claimChips = Math.max(0, shardNow.claimChips + (localNow.claimChips - baseline.claimChips));

        // Ledger: lines this server added since baseline join the shard's lines.
        List<String> fresh = new ArrayList<>(localNow.legitimacyEvents);
        fresh.removeAll(new LinkedHashSet<>(baseline.legitimacyEvents));
        if (!fresh.isEmpty()) {
            List<String> union = unionEvents(shardNow.legitimacyEvents, fresh);
            out.legitimacyEvents.clear();
            out.legitimacyEvents.addAll(union);
        }

        // Leader pair: moves only on a succession THIS server observed
        // (local differs from baseline) that the shard has not already
        // recorded at an equal-or-later day.
        boolean localMoved = !java.util.Objects.equals(localNow.leader, baseline.leader)
                || localNow.leaderSince != baseline.leaderSince;
        if (localMoved && localNow.leaderSince >= shardNow.leaderSince
                && !(localNow.leader == null || localNow.leader.isEmpty())) {
            out.leader = localNow.leader;
            out.leaderSince = localNow.leaderSince;
        }
        return out;
    }
}
