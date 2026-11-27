package com.argutus.crown.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * §C8: silent occupation state for one conquered claim. ONE number
 * (settling %) is all the player ever sees, in an info view. The
 * occupation module dispatches ZERO notifications (tested invariant).
 */
public final class OccupationRec {
    public String claimKey = "";
    public UUID holder;
    public UUID previousOwner;
    public double settling;          // 0..100
    public double foreignness;       // 0..1 ethnic/faith distance at conquest
    public long sinceDay;

    public OccupationRec() {}

    public OccupationRec(String claimKey, UUID holder, UUID previousOwner, double foreignness, long sinceDay) {
        this.claimKey = claimKey; this.holder = holder; this.previousOwner = previousOwner;
        this.foreignness = foreignness; this.sinceDay = sinceDay; this.settling = 0;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("claimKey", claimKey);
        m.put("holder", String.valueOf(holder));
        m.put("previousOwner", String.valueOf(previousOwner));
        m.put("settling", settling);
        m.put("foreignness", foreignness);
        m.put("sinceDay", sinceDay);
        return m;
    }

    public static OccupationRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("claimKey") == null) return null;
        OccupationRec r = new OccupationRec();
        r.claimKey = String.valueOf(m.get("claimKey"));
        try { r.holder = UUID.fromString(String.valueOf(m.get("holder"))); } catch (Exception e) { return null; }
        try { r.previousOwner = UUID.fromString(String.valueOf(m.get("previousOwner"))); } catch (Exception e) { r.previousOwner = null; }
        r.settling = SubjectRec.dbl(m.get("settling"), 0);
        r.foreignness = SubjectRec.dbl(m.get("foreignness"), 0);
        r.sinceDay = SubjectRec.lng(m.get("sinceDay"), 0);
        return r;
    }
}
