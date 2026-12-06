package com.argutus.crown.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * §C2: a fabrication project — a faction-level project (config days,
 * treasury cost, attribution risk) that manufactures a claim on a
 * foreign claim. The claim never blocks on espionage existing; when
 * espionage ships it only accelerates/improves this.
 */
public final class FabricationRec {
    public UUID faction;
    public UUID targetFaction;
    public String claimKey = "";
    public long startDay;
    public long completesDay;

    public FabricationRec() {}

    public FabricationRec(UUID faction, UUID targetFaction, String claimKey, long startDay, long completesDay) {
        this.faction = faction; this.targetFaction = targetFaction; this.claimKey = claimKey;
        this.startDay = startDay; this.completesDay = completesDay;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("faction", String.valueOf(faction));
        m.put("targetFaction", String.valueOf(targetFaction));
        m.put("claimKey", claimKey);
        m.put("startDay", startDay);
        m.put("completesDay", completesDay);
        return m;
    }

    public static FabricationRec fromMap(Map<String, Object> m) {
        if (m == null) return null;
        FabricationRec r = new FabricationRec();
        try { r.faction = UUID.fromString(String.valueOf(m.get("faction"))); } catch (Exception e) { return null; }
        try { r.targetFaction = UUID.fromString(String.valueOf(m.get("targetFaction"))); } catch (Exception e) { return null; }
        r.claimKey = SubjectRec.str(m.get("claimKey"), "");
        r.startDay = SubjectRec.lng(m.get("startDay"), 0);
        r.completesDay = SubjectRec.lng(m.get("completesDay"), 0);
        return r;
    }
}
