package com.argutus.crown.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * No burned money (Tyler 2026-12-11): a failed external credit is
 * QUEUED here and retried (enable + daily cycle), never destroyed.
 * kind: TREASURY (faction uuid) | PLAYER (player uuid).
 * Additive record — old saves simply lack the list.
 */
public final class PayoutRec {
    public String id = "";
    public String kind = "";
    public String targetKey = "";
    public double amount;
    public String label = "";
    public String state = "PENDING"; // PENDING | PAID

    public PayoutRec() {}

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id); m.put("kind", kind); m.put("targetKey", targetKey);
        m.put("amount", amount); m.put("label", label); m.put("state", state);
        return m;
    }

    public static PayoutRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        PayoutRec r = new PayoutRec();
        r.id = String.valueOf(m.get("id"));
        r.kind = SubjectRec.str(m.get("kind"), "");
        r.targetKey = SubjectRec.str(m.get("targetKey"), "");
        r.amount = SubjectRec.dbl(m.get("amount"), 0);
        r.label = SubjectRec.str(m.get("label"), "");
        r.state = SubjectRec.str(m.get("state"), "PENDING");
        return r;
    }
}
