package com.argutus.crown.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * §C4: a pretender — a named claimant who emerges when legitimacy rots.
 * v1.0 ships pretenders as political pressure + claimant records (events,
 * foreign funding, defection risk); Phase 9 arms them into civil wars.
 */
public final class PretenderRec {
    public String id;
    public UUID faction;
    public String claimantName = "";
    public String claimantUuid = "";      // "" when the claimant is an off-map person
    public String kind = "FORMER_LEADER"; // FORMER_LEADER | SENIOR_OFFICER | EXILED_OFFICER
    public double strength;               // 0..100 pressure
    public double fundingTotal;           // foreign money routed to the claim (purse + fund)
    public double claimantFund;           // court-in-exile fund: funding that could not land in the claimant's purse (additive, 1.2.12)
    public long emergedDay;
    public String status = "ACTIVE";      // ACTIVE | COLLAPSED (legitimacy recovered / claimant faded)

    public PretenderRec() {}

    public PretenderRec(String id, UUID faction, String claimantName, String claimantUuid, String kind, long day) {
        this.id = id; this.faction = faction; this.claimantName = claimantName;
        this.claimantUuid = claimantUuid == null ? "" : claimantUuid; this.kind = kind; this.emergedDay = day;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("faction", String.valueOf(faction));
        m.put("claimantName", claimantName);
        m.put("claimantUuid", claimantUuid);
        m.put("kind", kind);
        m.put("strength", strength);
        m.put("fundingTotal", fundingTotal);
        m.put("claimantFund", claimantFund);
        m.put("emergedDay", emergedDay);
        m.put("status", status);
        return m;
    }

    public static PretenderRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        PretenderRec r = new PretenderRec();
        r.id = String.valueOf(m.get("id"));
        try { r.faction = UUID.fromString(String.valueOf(m.get("faction"))); } catch (Exception e) { return null; }
        r.claimantName = SubjectRec.str(m.get("claimantName"), "");
        r.claimantUuid = SubjectRec.str(m.get("claimantUuid"), "");
        r.kind = SubjectRec.str(m.get("kind"), "FORMER_LEADER");
        r.strength = SubjectRec.dbl(m.get("strength"), 0);
        r.fundingTotal = SubjectRec.dbl(m.get("fundingTotal"), 0);
        r.claimantFund = SubjectRec.dbl(m.get("claimantFund"), 0); // absent in old saves
        r.emergedDay = SubjectRec.lng(m.get("emergedDay"), 0);
        r.status = SubjectRec.str(m.get("status"), "ACTIVE");
        return r;
    }
}
