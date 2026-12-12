package com.argutus.crown.store;

import com.argutus.crown.logic.LegitimacyMath;
import com.argutus.crown.model.CharterRec;
import com.argutus.crown.model.ClaimRec;
import com.argutus.crown.model.CoalitionRec;
import com.argutus.crown.model.DiscoveryRec;
import com.argutus.crown.model.FabricationRec;
import com.argutus.crown.model.OccupationRec;
import com.argutus.crown.model.PayoutRec;
import com.argutus.crown.model.PretenderRec;
import com.argutus.crown.model.ProposalRec;
import com.argutus.crown.model.SaleOfferRec;
import com.argutus.crown.model.SubjectRec;
import com.argutus.crown.model.UnionRec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The whole Crown state as a pure in-memory model (no Bukkit types) so
 * the codec and the manager's bookkeeping stay unit-testable. CrownStore
 * persists it to crown.yml.
 *
 * Encoded string ledgers (house pattern, see FaithData):
 *   legitimacyEvents: "factionUuid|day|delta|kind|detail"  (append-only;
 *     legitimacy is DERIVED from this ledger and nothing else - §C4)
 *   lostClaims:       "factionUuid|claimKey|dayLost"       (historical claims)
 *   cores:            "factionUuid|claimKey|sinceDay|share" (derived cache)
 *   missions:         "factionUuid|treeId|nodeId,nodeId"   (completed nodes)
 *   monuments:        "factionUuid|day|text"
 *   warsEnded:        "pairKey|endedAtMillis"              (victory/defeat already booked)
 *   warWatch:         "uuidA|uuidB|scoreA|scoreB"          (last seen scores of live wars)
 */
public final class CrownData {
    public final List<SubjectRec> subjects = new ArrayList<>();
    public final List<ClaimRec> claims = new ArrayList<>();
    public final List<OccupationRec> occupations = new ArrayList<>();
    public final List<PretenderRec> pretenders = new ArrayList<>();
    public final List<CoalitionRec> coalitions = new ArrayList<>();
    public final List<UnionRec> unions = new ArrayList<>();
    public final List<ProposalRec> proposals = new ArrayList<>();
    public final List<FabricationRec> fabrications = new ArrayList<>();
    // §C12 (Phase 10): charters, discoveries, the Frontier Bounty Fund
    // (a ledger balance fed ONLY by charter fees — R17), casus-belli
    // grants (Schemes R55), claim-discount rebates already paid, and
    // per-war Letters §L7.2 verdicts already consumed.
    public final List<CharterRec> charters = new ArrayList<>();
    public final List<DiscoveryRec> discoveries = new ArrayList<>();
    // 1.2.8 (audit NEW-1): charter sale offers — two-party instruments
    // the buyer side answers; a sale never executes in the seller's act.
    public final List<SaleOfferRec> saleOffers = new ArrayList<>();
    public final List<String> casusBelli = new ArrayList<>();      // "victimUuid|fabricatorUuid|day|reason"
    public final List<String> prospects = new ArrayList<>();       // §C12.5: "charterId|day|label|world:cx:cz"
    public final List<String> rebatedClaims = new ArrayList<>();   // "factionUuid|claimKey" — discount rebate paid once per claim
    public final Map<String, String> warDeclarations = new LinkedHashMap<>(); // pairKey -> "declarerUuid|factor|days|warStartDay"
    public double bountyFund;
    public int charterSeq, discoverySeq, saleOfferSeq;
    // No burned money (Tyler 2026-12-11), additive: failed external
    // credits queue here for retry instead of being destroyed.
    public final List<PayoutRec> pendingPayouts = new ArrayList<>();
    public int payoutSeq;

    public final Map<String, Double> exhaustion = new LinkedHashMap<>();  // factionId -> 0..100
    public final Map<String, Double> infamy = new LinkedHashMap<>();
    public final Map<String, Double> prestige = new LinkedHashMap<>();
    public final Map<String, Integer> claimChips = new LinkedHashMap<>();
    public final Map<String, String> leaderHistory = new LinkedHashMap<>(); // factionId -> leader uuid
    public final Map<String, Long> leaderSince = new LinkedHashMap<>();     // factionId -> epoch day
    public final Map<String, String> lastOwner = new LinkedHashMap<>();     // claimKey -> factionId
    public final Map<String, Long> weeklyMarks = new LinkedHashMap<>();     // "key:factionId" -> last weekly-processed epoch day

    public final List<String> legitimacyEvents = new ArrayList<>();
    public final List<String> lostClaims = new ArrayList<>();
    public final List<String> cores = new ArrayList<>();
    public final List<String> missions = new ArrayList<>();
    public final List<String> monuments = new ArrayList<>();
    public final List<String> warsEnded = new ArrayList<>();
    public final List<String> warWatch = new ArrayList<>();
    public final List<String> claimantPool = new ArrayList<>();   // "factionUuid|playerUuid|FORMER_LEADER|dayAdded"
    public final List<String> warAssents = new ArrayList<>();     // §C11: "juniorUuid|grantedDay|expiresDay" — the sovereign's assent to a junior's separate war
    public final List<String> archivedCharters = new ArrayList<>(); // §C11: "juniorUuid|seniorUuid|day|government|docKind" — United Kingdom charter record

    public String lastDailyDate = "";
    public boolean catchUpDone;
    // §C13: persistent migration marker — true once this server's
    // global standings have been sharded into the shared standings
    // directory. CrownStore omits the global fields from crown.yml
    // whenever this stands, so the migration can never re-run.
    public boolean standingsMigrated;
    public int claimSeq, proposalSeq, pretenderSeq, coalitionSeq;

    // ---- lookups ----

    public SubjectRec subjectOf(UUID factionId) {
        for (SubjectRec s : subjects) if (s.subject.equals(factionId) && !"ENDED".equals(s.status)) return s;
        return null;
    }

    public List<SubjectRec> subjectsOf(UUID overlordId) {
        List<SubjectRec> out = new ArrayList<>();
        for (SubjectRec s : subjects) if (s.overlord.equals(overlordId) && !"ENDED".equals(s.status)) out.add(s);
        return out;
    }

    public List<ClaimRec> claimsOf(UUID holderId) {
        List<ClaimRec> out = new ArrayList<>();
        for (ClaimRec c : claims) if (c.holder.equals(holderId)) out.add(c);
        return out;
    }

    public OccupationRec occupationAt(String claimKey) {
        for (OccupationRec o : occupations) if (o.claimKey.equals(claimKey)) return o;
        return null;
    }

    public PretenderRec activePretenderOf(UUID factionId) {
        for (PretenderRec p : pretenders) if (p.faction.equals(factionId) && "ACTIVE".equals(p.status)) return p;
        return null;
    }

    public CoalitionRec coalitionAgainst(UUID targetId) {
        for (CoalitionRec c : coalitions) if (c.target.equals(targetId) && !"RESOLVED".equals(c.status)) return c;
        return null;
    }

    public UnionRec unionInvolving(UUID factionId) {
        for (UnionRec u : unions)
            if ("ACTIVE".equals(u.status) && (u.senior.equals(factionId) || u.junior.equals(factionId))) return u;
        return null;
    }

    // ---- §C11 war assent (the union war rule, as data) ----

    /** Record the sovereign's assent for the junior partner to wage a separate war; valid through expiresDay inclusive. */
    public void grantWarAssent(UUID juniorId, long grantedDay, long expiresDay) {
        warAssents.removeIf(l -> l.startsWith(juniorId + "|"));
        warAssents.add(juniorId + "|" + grantedDay + "|" + expiresDay);
    }

    public boolean hasLiveWarAssent(UUID juniorId, long today) {
        String prefix = juniorId + "|";
        for (String line : warAssents) {
            if (!line.startsWith(prefix)) continue;
            String[] p = line.split("\\|", 3);
            if (p.length < 3) continue;
            try { if (today <= Long.parseLong(p[2])) return true; }
            catch (NumberFormatException ignored) {}
        }
        return false;
    }

    /** Expiry day of the junior's live assent, or -1 when none stands. */
    public long warAssentExpiry(UUID juniorId, long today) {
        String prefix = juniorId + "|";
        for (String line : warAssents) {
            if (!line.startsWith(prefix)) continue;
            String[] p = line.split("\\|", 3);
            if (p.length < 3) continue;
            try { long exp = Long.parseLong(p[2]); if (today <= exp) return exp; }
            catch (NumberFormatException ignored) {}
        }
        return -1;
    }

    // ---- §C12 lookups ----

    public CharterRec charterById(String id) {
        if (id == null) return null;
        for (CharterRec c : charters) if (c.id.equalsIgnoreCase(id)) return c;
        return null;
    }

    public SaleOfferRec saleOfferById(String id) {
        if (id == null) return null;
        for (SaleOfferRec o : saleOffers) if (o.id.equalsIgnoreCase(id)) return o;
        return null;
    }

    /** The one OPEN sale offer over a charter, or null (opening a new one voids the old — CharterEngine). */
    public SaleOfferRec openOfferFor(String charterId) {
        if (charterId == null) return null;
        for (SaleOfferRec o : saleOffers)
            if (o.charterId.equalsIgnoreCase(charterId) && "OPEN".equals(o.status)) return o;
        return null;
    }

    public DiscoveryRec discoveryByAnchor(String anchorKey) {
        for (DiscoveryRec d : discoveries) if (d.anchorKey.equals(anchorKey)) return d;
        return null;
    }

    public DiscoveryRec discoveryById(String id) {
        if (id == null) return null;
        for (DiscoveryRec d : discoveries) if (d.id.equalsIgnoreCase(id)) return d;
        return null;
    }

    public List<DiscoveryRec> discoveriesOf(String charterId) {
        List<DiscoveryRec> out = new ArrayList<>();
        for (DiscoveryRec d : discoveries) if (d.charterId.equals(charterId)) out.add(d);
        return out;
    }

    /** §C12.5 prospect lines ("charterId|day|label|world:cx:cz") of one charter — the public-facts read both legs share. */
    public List<String> prospectsOf(String charterId) {
        List<String> out = new ArrayList<>();
        for (String l : prospects) if (l.startsWith(charterId + "|")) out.add(l);
        return out;
    }

    // ---- legitimacy ledger (the ONLY way legitimacy ever moves - §C4) ----

    public void addLegitimacyEvent(UUID factionId, long day, double delta, String kind, String detail) {
        String safe = detail == null ? "" : detail.replace("|", "/");
        legitimacyEvents.add(factionId + "|" + day + "|" + delta + "|" + kind + "|" + safe);
        while (legitimacyEvents.size() > 4000) legitimacyEvents.remove(0);
    }

    public List<LegitimacyMath.Event> legitimacyEventsOf(UUID factionId) {
        List<LegitimacyMath.Event> out = new ArrayList<>();
        String prefix = factionId + "|";
        for (String line : legitimacyEvents) {
            if (!line.startsWith(prefix)) continue;
            String[] p = line.split("\\|", 5);
            if (p.length < 3) continue;
            try { out.add(new LegitimacyMath.Event(Double.parseDouble(p[2]), Long.parseLong(p[1]))); }
            catch (NumberFormatException ignored) {}
        }
        return out;
    }

    /** Recent human-readable causes for one faction, newest first: "day|delta|kind|detail". */
    public List<String> legitimacyCausesOf(UUID factionId, int limit) {
        List<String> out = new ArrayList<>();
        String prefix = factionId + "|";
        for (int i = legitimacyEvents.size() - 1; i >= 0 && out.size() < limit; i--) {
            String line = legitimacyEvents.get(i);
            if (line.startsWith(prefix)) out.add(line.substring(prefix.length()));
        }
        return out;
    }

    // ---- missions ----

    /** Completed node ids for a faction's tree ("" tree = none assigned yet). */
    public String missionTreeOf(UUID factionId) {
        String prefix = factionId + "|";
        for (String line : missions) if (line.startsWith(prefix)) {
            String[] p = line.split("\\|", 3);
            return p.length >= 2 ? p[1] : "";
        }
        return "";
    }

    public List<String> missionDoneOf(UUID factionId) {
        String prefix = factionId + "|";
        for (String line : missions) if (line.startsWith(prefix)) {
            String[] p = line.split("\\|", 3);
            if (p.length < 3 || p[2].isEmpty()) return List.of();
            return List.of(p[2].split(","));
        }
        return List.of();
    }

    public void setMissionState(UUID factionId, String treeId, List<String> doneNodes) {
        String prefix = factionId + "|";
        missions.removeIf(l -> l.startsWith(prefix));
        missions.add(factionId + "|" + treeId + "|" + String.join(",", doneNodes));
    }

    // ---- codec ----

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Map<String, Object>> l1 = new ArrayList<>(); subjects.forEach(r -> l1.add(r.toMap())); m.put("subjects", l1);
        List<Map<String, Object>> l2 = new ArrayList<>(); claims.forEach(r -> l2.add(r.toMap())); m.put("claims", l2);
        List<Map<String, Object>> l3 = new ArrayList<>(); occupations.forEach(r -> l3.add(r.toMap())); m.put("occupations", l3);
        List<Map<String, Object>> l4 = new ArrayList<>(); pretenders.forEach(r -> l4.add(r.toMap())); m.put("pretenders", l4);
        List<Map<String, Object>> l5 = new ArrayList<>(); coalitions.forEach(r -> l5.add(r.toMap())); m.put("coalitions", l5);
        List<Map<String, Object>> l6 = new ArrayList<>(); unions.forEach(r -> l6.add(r.toMap())); m.put("unions", l6);
        List<Map<String, Object>> l7 = new ArrayList<>(); proposals.forEach(r -> l7.add(r.toMap())); m.put("proposals", l7);
        List<Map<String, Object>> l8 = new ArrayList<>(); fabrications.forEach(r -> l8.add(r.toMap())); m.put("fabrications", l8);
        m.put("exhaustion", new LinkedHashMap<>(exhaustion));
        m.put("infamy", new LinkedHashMap<>(infamy));
        m.put("prestige", new LinkedHashMap<>(prestige));
        m.put("claimChips", new LinkedHashMap<>(claimChips));
        m.put("leaderHistory", new LinkedHashMap<>(leaderHistory));
        m.put("leaderSince", new LinkedHashMap<>(leaderSince));
        m.put("lastOwner", new LinkedHashMap<>(lastOwner));
        m.put("weeklyMarks", new LinkedHashMap<>(weeklyMarks));
        m.put("legitimacyEvents", new ArrayList<>(legitimacyEvents));
        m.put("lostClaims", new ArrayList<>(lostClaims));
        m.put("cores", new ArrayList<>(cores));
        m.put("missions", new ArrayList<>(missions));
        m.put("monuments", new ArrayList<>(monuments));
        m.put("claimantPool", new ArrayList<>(claimantPool));
        m.put("warAssents", new ArrayList<>(warAssents));
        m.put("archivedCharters", new ArrayList<>(archivedCharters));
        m.put("warsEnded", new ArrayList<>(warsEnded));
        m.put("warWatch", new ArrayList<>(warWatch));
        List<Map<String, Object>> l9 = new ArrayList<>(); charters.forEach(r -> l9.add(r.toMap())); m.put("charters", l9);
        List<Map<String, Object>> l11 = new ArrayList<>(); saleOffers.forEach(r -> l11.add(r.toMap())); m.put("saleOffers", l11);
        m.put("saleOfferSeq", saleOfferSeq);
        List<Map<String, Object>> l10 = new ArrayList<>(); discoveries.forEach(r -> l10.add(r.toMap())); m.put("discoveries", l10);
        m.put("casusBelli", new ArrayList<>(casusBelli));
        m.put("prospects", new ArrayList<>(prospects));
        m.put("rebatedClaims", new ArrayList<>(rebatedClaims));
        m.put("warDeclarations", new LinkedHashMap<>(warDeclarations));
        m.put("bountyFund", bountyFund);
        List<Map<String, Object>> l12 = new ArrayList<>(); pendingPayouts.forEach(r -> l12.add(r.toMap())); m.put("pendingPayouts", l12);
        m.put("payoutSeq", payoutSeq);
        m.put("charterSeq", charterSeq);
        m.put("discoverySeq", discoverySeq);
        m.put("lastDailyDate", lastDailyDate);
        m.put("catchUpDone", catchUpDone);
        m.put("standingsMigrated", standingsMigrated);
        m.put("claimSeq", claimSeq);
        m.put("proposalSeq", proposalSeq);
        m.put("pretenderSeq", pretenderSeq);
        m.put("coalitionSeq", coalitionSeq);
        return m;
    }

    @SuppressWarnings("unchecked")
    public static CrownData fromMap(Map<String, Object> m) {
        CrownData d = new CrownData();
        if (m == null) return d;
        for (Map<String, Object> r : mapList(m.get("subjects"))) { SubjectRec x = SubjectRec.fromMap(r); if (x != null) d.subjects.add(x); }
        for (Map<String, Object> r : mapList(m.get("claims"))) { ClaimRec x = ClaimRec.fromMap(r); if (x != null) d.claims.add(x); }
        for (Map<String, Object> r : mapList(m.get("occupations"))) { OccupationRec x = OccupationRec.fromMap(r); if (x != null) d.occupations.add(x); }
        for (Map<String, Object> r : mapList(m.get("pretenders"))) { PretenderRec x = PretenderRec.fromMap(r); if (x != null) d.pretenders.add(x); }
        for (Map<String, Object> r : mapList(m.get("coalitions"))) { CoalitionRec x = CoalitionRec.fromMap(r); if (x != null) d.coalitions.add(x); }
        for (Map<String, Object> r : mapList(m.get("unions"))) { UnionRec x = UnionRec.fromMap(r); if (x != null) d.unions.add(x); }
        for (Map<String, Object> r : mapList(m.get("proposals"))) { ProposalRec x = ProposalRec.fromMap(r); if (x != null) d.proposals.add(x); }
        for (Map<String, Object> r : mapList(m.get("fabrications"))) { FabricationRec x = FabricationRec.fromMap(r); if (x != null) d.fabrications.add(x); }
        dblMap(m.get("exhaustion"), d.exhaustion);
        dblMap(m.get("infamy"), d.infamy);
        dblMap(m.get("prestige"), d.prestige);
        if (m.get("claimChips") instanceof Map<?, ?> map) for (var e : map.entrySet())
            if (e.getValue() instanceof Number n) d.claimChips.put(String.valueOf(e.getKey()), n.intValue());
        if (m.get("leaderHistory") instanceof Map<?, ?> map) for (var e : map.entrySet())
            d.leaderHistory.put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
        if (m.get("leaderSince") instanceof Map<?, ?> map) for (var e : map.entrySet())
            if (e.getValue() instanceof Number n) d.leaderSince.put(String.valueOf(e.getKey()), n.longValue());
        if (m.get("lastOwner") instanceof Map<?, ?> map) for (var e : map.entrySet())
            d.lastOwner.put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
        strList(m.get("legitimacyEvents"), d.legitimacyEvents);
        strList(m.get("lostClaims"), d.lostClaims);
        strList(m.get("cores"), d.cores);
        strList(m.get("missions"), d.missions);
        strList(m.get("monuments"), d.monuments);
        strList(m.get("warsEnded"), d.warsEnded);
        strList(m.get("warWatch"), d.warWatch);
        strList(m.get("claimantPool"), d.claimantPool);
        strList(m.get("warAssents"), d.warAssents);
        strList(m.get("archivedCharters"), d.archivedCharters);
        if (m.get("weeklyMarks") instanceof Map<?, ?> map) for (var e : map.entrySet())
            if (e.getValue() instanceof Number n) d.weeklyMarks.put(String.valueOf(e.getKey()), n.longValue());
        for (Map<String, Object> r : mapList(m.get("charters"))) { CharterRec x = CharterRec.fromMap(r); if (x != null) d.charters.add(x); }
        for (Map<String, Object> r : mapList(m.get("saleOffers"))) { SaleOfferRec x = SaleOfferRec.fromMap(r); if (x != null) d.saleOffers.add(x); }
        d.saleOfferSeq = intOf(m.get("saleOfferSeq"));
        for (Map<String, Object> r : mapList(m.get("discoveries"))) { DiscoveryRec x = DiscoveryRec.fromMap(r); if (x != null) d.discoveries.add(x); }
        strList(m.get("casusBelli"), d.casusBelli);
        strList(m.get("prospects"), d.prospects);
        strList(m.get("rebatedClaims"), d.rebatedClaims);
        if (m.get("warDeclarations") instanceof Map<?, ?> map) for (var e : map.entrySet())
            d.warDeclarations.put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
        d.bountyFund = m.get("bountyFund") instanceof Number n ? n.doubleValue() : 0;
        for (Map<String, Object> r : mapList(m.get("pendingPayouts"))) { PayoutRec x = PayoutRec.fromMap(r); if (x != null) d.pendingPayouts.add(x); }
        d.payoutSeq = intOf(m.get("payoutSeq"));
        d.charterSeq = intOf(m.get("charterSeq"));
        d.discoverySeq = intOf(m.get("discoverySeq"));
        d.lastDailyDate = m.get("lastDailyDate") == null ? "" : String.valueOf(m.get("lastDailyDate"));
        d.catchUpDone = Boolean.TRUE.equals(m.get("catchUpDone"));
        d.standingsMigrated = Boolean.TRUE.equals(m.get("standingsMigrated"));
        d.claimSeq = intOf(m.get("claimSeq"));
        d.proposalSeq = intOf(m.get("proposalSeq"));
        d.pretenderSeq = intOf(m.get("pretenderSeq"));
        d.coalitionSeq = intOf(m.get("coalitionSeq"));
        return d;
    }

    private static int intOf(Object o) { return o instanceof Number n ? n.intValue() : 0; }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> mapList(Object o) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (o instanceof List<?> l) for (Object e : l) if (e instanceof Map<?, ?>) out.add((Map<String, Object>) e);
        return out;
    }

    private static void dblMap(Object o, Map<String, Double> into) {
        if (o instanceof Map<?, ?> map) for (var e : map.entrySet())
            if (e.getValue() instanceof Number n) into.put(String.valueOf(e.getKey()), n.doubleValue());
    }

    private static void strList(Object o, List<String> into) {
        if (o instanceof List<?> l) for (Object e : l) if (e != null) into.add(String.valueOf(e));
    }
}
