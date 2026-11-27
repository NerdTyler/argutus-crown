package com.argutus.crown.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A pending leader-to-leader proposal. Diplomacy acts are never upkeep:
 * a proposal is made by a leader, answered by a leader (or it expires).
 * The Director NEVER proposes subjugation of a player faction (§C1) —
 * proposals only ever originate from player leaders or the admin surface.
 * Kinds: SUBJUGATION (from = would-be overlord, to = would-be subject),
 * PROTECTION (from = would-be subject seeking an overlord, to = overlord),
 * UNION (either leader, naming the shared sovereign).
 */
public final class ProposalRec {
    public String id;
    public UUID fromFaction;
    public UUID toFaction;
    public String kind = "SUBJUGATION";   // SUBJUGATION | PROTECTION | UNION
    public String subjectType = "VASSAL"; // for SUBJUGATION/PROTECTION
    public String sovereignName = "";     // for UNION
    public long createdDay;
    public long expiresDay;
    public String status = "PENDING";     // PENDING | ACCEPTED | DECLINED | EXPIRED

    public ProposalRec() {}

    public ProposalRec(String id, UUID from, UUID to, String kind, String subjectType, String sovereignName, long createdDay, long expiresDay) {
        this.id = id; this.fromFaction = from; this.toFaction = to; this.kind = kind;
        this.subjectType = subjectType; this.sovereignName = sovereignName == null ? "" : sovereignName;
        this.createdDay = createdDay; this.expiresDay = expiresDay;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("fromFaction", String.valueOf(fromFaction));
        m.put("toFaction", String.valueOf(toFaction));
        m.put("kind", kind);
        m.put("subjectType", subjectType);
        m.put("sovereignName", sovereignName);
        m.put("createdDay", createdDay);
        m.put("expiresDay", expiresDay);
        m.put("status", status);
        return m;
    }

    public static ProposalRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        ProposalRec r = new ProposalRec();
        r.id = String.valueOf(m.get("id"));
        try { r.fromFaction = UUID.fromString(String.valueOf(m.get("fromFaction"))); } catch (Exception e) { return null; }
        try { r.toFaction = UUID.fromString(String.valueOf(m.get("toFaction"))); } catch (Exception e) { return null; }
        r.kind = SubjectRec.str(m.get("kind"), "SUBJUGATION");
        r.subjectType = SubjectRec.str(m.get("subjectType"), "VASSAL");
        r.sovereignName = SubjectRec.str(m.get("sovereignName"), "");
        r.createdDay = SubjectRec.lng(m.get("createdDay"), 0);
        r.expiresDay = SubjectRec.lng(m.get("expiresDay"), 0);
        r.status = SubjectRec.str(m.get("status"), "PENDING");
        return r;
    }
}
