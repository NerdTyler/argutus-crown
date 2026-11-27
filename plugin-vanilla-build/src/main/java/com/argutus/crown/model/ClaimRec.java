package com.argutus.crown.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * §C2: a diplomatic claim held by one faction on one claim (chunk key
 * "world:x:z") of another faction. Grants a pressing CB, reduced occupation
 * friction there, and a renounceable diplomatic chip. Expires unless
 * renewed by presence. Kinds: HISTORICAL (we held it within memory),
 * HOLY (a holy site of our faith stands there), FABRICATED (a completed
 * fabrication project), MISSION (mission-tree reward), CHIP (a spent
 * diplomatic claim chip).
 */
public final class ClaimRec {
    public String id;
    public UUID holder;
    public UUID targetFaction;
    public String claimKey = "";
    public String kind = "HISTORICAL";
    public long createdDay;
    public long lastRenewedDay;

    public ClaimRec() {}

    public ClaimRec(String id, UUID holder, UUID targetFaction, String claimKey, String kind, long day) {
        this.id = id; this.holder = holder; this.targetFaction = targetFaction;
        this.claimKey = claimKey; this.kind = kind; this.createdDay = day; this.lastRenewedDay = day;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("holder", String.valueOf(holder));
        m.put("targetFaction", String.valueOf(targetFaction));
        m.put("claimKey", claimKey);
        m.put("kind", kind);
        m.put("createdDay", createdDay);
        m.put("lastRenewedDay", lastRenewedDay);
        return m;
    }

    public static ClaimRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        ClaimRec r = new ClaimRec();
        r.id = String.valueOf(m.get("id"));
        try { r.holder = UUID.fromString(String.valueOf(m.get("holder"))); } catch (Exception e) { return null; }
        try { r.targetFaction = UUID.fromString(String.valueOf(m.get("targetFaction"))); } catch (Exception e) { return null; }
        r.claimKey = SubjectRec.str(m.get("claimKey"), "");
        r.kind = SubjectRec.str(m.get("kind"), "HISTORICAL");
        r.createdDay = SubjectRec.lng(m.get("createdDay"), 0);
        r.lastRenewedDay = SubjectRec.lng(m.get("lastRenewedDay"), r.createdDay);
        return r;
    }
}
