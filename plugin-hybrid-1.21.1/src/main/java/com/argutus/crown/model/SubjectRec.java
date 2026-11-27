package com.argutus.crown.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * §C1: one subject relationship. Types carry government-flavored names in
 * the GUI; mechanically VASSAL joins defensive + offensive wars, TRIBUTARY
 * pays more and joins defensive only, PUPPET pays least and is most tightly
 * held (liberty desire grows slower), UNION is the §C11 personal-union
 * special case (no tribute, mutual defense automatic).
 */
public final class SubjectRec {
    public UUID subject;
    public UUID overlord;
    public String type = "VASSAL";        // VASSAL | TRIBUTARY | PUPPET | UNION
    public String origin = "DIPLOMACY";   // PEACE | DIPLOMACY | LIBERATION | UNION
    public long sinceDay;
    public String status = "ACTIVE";      // ACTIVE | DEMANDING | REBELLING | ENDED
    public double libertyDesire;
    public double tributeDaily;
    public long integrationStartDay = -1; // >= 0 while integration is running
    public long rebellionStartDay = -1;   // >= 0 while the rebellion grace clock runs
    public double arrears;                // unpaid tribute (treasury too empty)

    public SubjectRec() {}

    public SubjectRec(UUID subject, UUID overlord, String type, String origin, long sinceDay, double tributeDaily) {
        this.subject = subject; this.overlord = overlord; this.type = type; this.origin = origin;
        this.sinceDay = sinceDay; this.tributeDaily = tributeDaily;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("subject", String.valueOf(subject));
        m.put("overlord", String.valueOf(overlord));
        m.put("type", type);
        m.put("origin", origin);
        m.put("sinceDay", sinceDay);
        m.put("status", status);
        m.put("libertyDesire", libertyDesire);
        m.put("tributeDaily", tributeDaily);
        m.put("integrationStartDay", integrationStartDay);
        m.put("rebellionStartDay", rebellionStartDay);
        m.put("arrears", arrears);
        return m;
    }

    public static SubjectRec fromMap(Map<String, Object> m) {
        if (m == null) return null;
        SubjectRec r = new SubjectRec();
        try { r.subject = UUID.fromString(String.valueOf(m.get("subject"))); } catch (Exception e) { return null; }
        try { r.overlord = UUID.fromString(String.valueOf(m.get("overlord"))); } catch (Exception e) { return null; }
        r.type = str(m.get("type"), "VASSAL");
        r.origin = str(m.get("origin"), "DIPLOMACY");
        r.sinceDay = lng(m.get("sinceDay"), 0);
        r.status = str(m.get("status"), "ACTIVE");
        r.libertyDesire = dbl(m.get("libertyDesire"), 0);
        r.tributeDaily = dbl(m.get("tributeDaily"), 0);
        r.integrationStartDay = lng(m.get("integrationStartDay"), -1);
        r.rebellionStartDay = lng(m.get("rebellionStartDay"), -1);
        r.arrears = dbl(m.get("arrears"), 0);
        return r;
    }

    static String str(Object o, String def) { return o == null ? def : String.valueOf(o); }
    static double dbl(Object o, double def) { return o instanceof Number n ? n.doubleValue() : def; }
    static long lng(Object o, long def) { return o instanceof Number n ? n.longValue() : def; }
}
