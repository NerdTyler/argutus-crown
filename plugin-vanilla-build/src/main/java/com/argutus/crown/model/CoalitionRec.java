package com.argutus.crown.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * §C5: a coalition against one over-infamous faction. Membership is a
 * stance; the only act is the shared punitive war (humbling terms —
 * never annexation beyond members' own separate claims). The target
 * SEES it forming: dread is the point.
 */
public final class CoalitionRec {
    public String id;
    public UUID target;
    public final List<UUID> members = new ArrayList<>();   // joined (accepted the stance)
    public final List<UUID> invited = new ArrayList<>();   // invited, not yet answered
    public long formedDay;
    public String status = "FORMING";   // FORMING | ACTIVE | RESOLVED

    public CoalitionRec() {}

    public CoalitionRec(String id, UUID target, long formedDay) {
        this.id = id; this.target = target; this.formedDay = formedDay;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("target", String.valueOf(target));
        List<String> mem = new ArrayList<>(); members.forEach(u -> mem.add(String.valueOf(u)));
        List<String> inv = new ArrayList<>(); invited.forEach(u -> inv.add(String.valueOf(u)));
        m.put("members", mem);
        m.put("invited", inv);
        m.put("formedDay", formedDay);
        m.put("status", status);
        return m;
    }

    @SuppressWarnings("unchecked")
    public static CoalitionRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        CoalitionRec r = new CoalitionRec();
        r.id = String.valueOf(m.get("id"));
        try { r.target = UUID.fromString(String.valueOf(m.get("target"))); } catch (Exception e) { return null; }
        if (m.get("members") instanceof List<?> l) for (Object o : l) try { r.members.add(UUID.fromString(String.valueOf(o))); } catch (Exception ignored) {}
        if (m.get("invited") instanceof List<?> l) for (Object o : l) try { r.invited.add(UUID.fromString(String.valueOf(o))); } catch (Exception ignored) {}
        r.formedDay = SubjectRec.lng(m.get("formedDay"), 0);
        r.status = SubjectRec.str(m.get("status"), "FORMING");
        return r;
    }
}
