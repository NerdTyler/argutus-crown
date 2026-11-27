package com.argutus.crown.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * §C11: a personal union — one sovereign standing first in the active
 * lines of two factions. The junior partner becomes a UNION subject of
 * the senior (see SubjectRec) but keeps its own government, constitution,
 * Director and citizens. Per-generation: every succession in either
 * partner re-tests it. A union held a full generation with high
 * legitimacy in both partners unlocks the UNITED KINGDOM decision — the
 * only peaceful full-merge path in the game.
 */
public final class UnionRec {
    public UUID senior;
    public UUID junior;
    public String sovereignName = "";   // the one person wearing both crowns
    public long sinceDay;
    public double strain;               // 0..100; sustained high strain dissolves at re-test
    public long lastRetestDay;
    public String status = "ACTIVE";    // ACTIVE | DISSOLVED | MERGED

    public UnionRec() {}

    public UnionRec(UUID senior, UUID junior, String sovereignName, long sinceDay) {
        this.senior = senior; this.junior = junior; this.sovereignName = sovereignName;
        this.sinceDay = sinceDay; this.lastRetestDay = sinceDay;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("senior", String.valueOf(senior));
        m.put("junior", String.valueOf(junior));
        m.put("sovereignName", sovereignName);
        m.put("sinceDay", sinceDay);
        m.put("strain", strain);
        m.put("lastRetestDay", lastRetestDay);
        m.put("status", status);
        return m;
    }

    public static UnionRec fromMap(Map<String, Object> m) {
        if (m == null) return null;
        UnionRec r = new UnionRec();
        try { r.senior = UUID.fromString(String.valueOf(m.get("senior"))); } catch (Exception e) { return null; }
        try { r.junior = UUID.fromString(String.valueOf(m.get("junior"))); } catch (Exception e) { return null; }
        r.sovereignName = SubjectRec.str(m.get("sovereignName"), "");
        r.sinceDay = SubjectRec.lng(m.get("sinceDay"), 0);
        r.strain = SubjectRec.dbl(m.get("strain"), 0);
        r.lastRetestDay = SubjectRec.lng(m.get("lastRetestDay"), r.sinceDay);
        r.status = SubjectRec.str(m.get("status"), "ACTIVE");
        return r;
    }
}
