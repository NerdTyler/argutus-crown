package com.argutus.crown.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * §C12.3: a discovery — the first recorded visit to one vanilla structure
 * instance under an active charter. Keyed forever by anchorKey (world,
 * type, anchor block coords): the same instance is never double-credited.
 * Holder fields snapshot the charter's holder at discovery time — trading
 * the charter later never rewrites who found what (§C12.2).
 * Guests are per-structure, named by hand by the holder (R19 — no
 * alliance auto-extension, ever).
 */
public final class DiscoveryRec {
    public String id = "";
    public String anchorKey = "";
    public String typeId = "";
    public boolean major;
    public String world = "world";
    public int ax, ay, az;
    public String claimKey = "";             // "world:cx:cz" of the anchor chunk (the discovery's home claim)
    public String charterId = "";
    public UUID discoverer;                  // the player whose position triggered the poll (never a citizen)
    public String holderKind = "FACTION";
    public UUID holderPlayer;
    public UUID holderFaction;
    public String holderCompany = "";
    public long day;
    public boolean crownClaimCreated;        // a MAJOR discovery minted its §C2 claim (§C12.3)
    public boolean pacified;                 // guardians/spawners cleared (threat bounty, §C12.2)
    public boolean announced;                // exploited openly / claimed over / announced (§C12.6 privacy ends)
    public final List<String> guests = new ArrayList<>(); // player UUID strings, holder-named (R19)

    public DiscoveryRec() {}

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id); m.put("anchorKey", anchorKey); m.put("typeId", typeId); m.put("major", major);
        m.put("world", world); m.put("ax", ax); m.put("ay", ay); m.put("az", az);
        m.put("claimKey", claimKey); m.put("charterId", charterId);
        m.put("discoverer", String.valueOf(discoverer));
        m.put("holderKind", holderKind);
        m.put("holderPlayer", String.valueOf(holderPlayer));
        m.put("holderFaction", String.valueOf(holderFaction));
        m.put("holderCompany", holderCompany);
        m.put("day", day); m.put("crownClaimCreated", crownClaimCreated);
        m.put("pacified", pacified); m.put("announced", announced);
        m.put("guests", String.join(",", guests));
        return m;
    }

    public static DiscoveryRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        DiscoveryRec r = new DiscoveryRec();
        r.id = SubjectRec.str(m.get("id"), "");
        r.anchorKey = SubjectRec.str(m.get("anchorKey"), "");
        r.typeId = SubjectRec.str(m.get("typeId"), "");
        r.major = Boolean.TRUE.equals(m.get("major"));
        r.world = SubjectRec.str(m.get("world"), "world");
        r.ax = (int) SubjectRec.lng(m.get("ax"), 0);
        r.ay = (int) SubjectRec.lng(m.get("ay"), 0);
        r.az = (int) SubjectRec.lng(m.get("az"), 0);
        r.claimKey = SubjectRec.str(m.get("claimKey"), "");
        r.charterId = SubjectRec.str(m.get("charterId"), "");
        r.discoverer = CharterRec.uuidOrNull(m.get("discoverer"));
        r.holderKind = SubjectRec.str(m.get("holderKind"), "FACTION");
        r.holderPlayer = CharterRec.uuidOrNull(m.get("holderPlayer"));
        r.holderFaction = CharterRec.uuidOrNull(m.get("holderFaction"));
        r.holderCompany = SubjectRec.str(m.get("holderCompany"), "");
        r.day = SubjectRec.lng(m.get("day"), 0);
        r.crownClaimCreated = Boolean.TRUE.equals(m.get("crownClaimCreated"));
        r.pacified = Boolean.TRUE.equals(m.get("pacified"));
        r.announced = Boolean.TRUE.equals(m.get("announced"));
        String g = SubjectRec.str(m.get("guests"), "");
        if (!g.isEmpty()) for (String s : g.split(",")) if (!s.isBlank()) r.guests.add(s.trim());
        return r;
    }
}
