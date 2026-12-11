package com.argutus.crown.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * §C12.1: a charter — a named, time-limited exploration right over a
 * frontier region. Holder kinds: PLAYER (personal), FACTION (standard /
 * grand, or a company charter's home faction countersign), COMPANY
 * (standard under license; holderCompany carries the Companies id,
 * holderFaction the countersigning home faction when one exists).
 * A charter is NOT land (§C12.7) and never behaves like land.
 */
public final class CharterRec {
    public String id = "";
    public String clazz = "STANDARD";        // PERSONAL | STANDARD | GRAND
    public String holderKind = "FACTION";    // PLAYER | FACTION | COMPANY
    public UUID holderPlayer;                // personal holder (PLAYER kind)
    public UUID holderFaction;               // faction holder / company home faction
    public String holderCompany = "";        // company id (COMPANY kind)
    public String world = "world";
    public int centerCx, centerCz;
    public int radius;
    public long issuedDay, expiryDay;
    public String state = "ACTIVE";          // ACTIVE | EXPIRED | TRANSFERRED-OUT | VOIDED
    public String lineage = "";              // renewal lineage: legitimacy fires once per lineage (§C12.3/C12.8)
    public boolean legitimacyFired;
    // No burned money (Tyler 2026-12-11), additive: this charter's
    // Frontier Bounty Fund accounting — fees in, bounties/rebates out,
    // and the funder rail the residual returns to on close. Old saves
    // read 0/"" and return nothing (their fees are unattributable).
    public double bountyFeesIn;
    public double bountyPaidOut;
    public String bountyFunderKey = "";   // "FACTION:<uuid>" | "PLAYER:<uuid>" | ""
    public boolean bountyResidualReturned;
    public long seq;                         // issue order (attribution tie-break, §C12.6)

    public CharterRec() {}

    public CharterRec(String id, String clazz, String holderKind, UUID holderPlayer, UUID holderFaction,
                      String holderCompany, String world, int cx, int cz, int radius,
                      long issuedDay, long expiryDay, long seq) {
        this.id = id; this.clazz = clazz; this.holderKind = holderKind;
        this.holderPlayer = holderPlayer; this.holderFaction = holderFaction;
        this.holderCompany = holderCompany == null ? "" : holderCompany;
        this.world = world; this.centerCx = cx; this.centerCz = cz; this.radius = radius;
        this.issuedDay = issuedDay; this.expiryDay = expiryDay; this.seq = seq;
        this.lineage = id;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id); m.put("clazz", clazz); m.put("holderKind", holderKind);
        m.put("holderPlayer", String.valueOf(holderPlayer));
        m.put("holderFaction", String.valueOf(holderFaction));
        m.put("holderCompany", holderCompany);
        m.put("world", world); m.put("centerCx", centerCx); m.put("centerCz", centerCz);
        m.put("radius", radius); m.put("issuedDay", issuedDay); m.put("expiryDay", expiryDay);
        m.put("state", state); m.put("lineage", lineage);
        m.put("legitimacyFired", legitimacyFired); m.put("seq", seq);
        m.put("bountyFeesIn", bountyFeesIn); m.put("bountyPaidOut", bountyPaidOut);
        m.put("bountyFunderKey", bountyFunderKey); m.put("bountyResidualReturned", bountyResidualReturned);
        return m;
    }

    public static CharterRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        CharterRec r = new CharterRec();
        r.id = SubjectRec.str(m.get("id"), "");
        r.clazz = SubjectRec.str(m.get("clazz"), "STANDARD");
        r.holderKind = SubjectRec.str(m.get("holderKind"), "FACTION");
        r.holderPlayer = uuidOrNull(m.get("holderPlayer"));
        r.holderFaction = uuidOrNull(m.get("holderFaction"));
        r.holderCompany = SubjectRec.str(m.get("holderCompany"), "");
        r.world = SubjectRec.str(m.get("world"), "world");
        r.centerCx = (int) SubjectRec.lng(m.get("centerCx"), 0);
        r.centerCz = (int) SubjectRec.lng(m.get("centerCz"), 0);
        r.radius = (int) SubjectRec.lng(m.get("radius"), 0);
        r.issuedDay = SubjectRec.lng(m.get("issuedDay"), 0);
        r.expiryDay = SubjectRec.lng(m.get("expiryDay"), 0);
        r.state = SubjectRec.str(m.get("state"), "ACTIVE");
        r.lineage = SubjectRec.str(m.get("lineage"), r.id);
        r.legitimacyFired = Boolean.TRUE.equals(m.get("legitimacyFired"));
        r.seq = SubjectRec.lng(m.get("seq"), 0);
        r.bountyFeesIn = SubjectRec.dbl(m.get("bountyFeesIn"), 0);
        r.bountyPaidOut = SubjectRec.dbl(m.get("bountyPaidOut"), 0);
        r.bountyFunderKey = SubjectRec.str(m.get("bountyFunderKey"), "");
        r.bountyResidualReturned = Boolean.TRUE.equals(m.get("bountyResidualReturned"));
        return r;
    }

    static UUID uuidOrNull(Object o) {
        if (o == null) return null;
        try { return UUID.fromString(String.valueOf(o)); } catch (IllegalArgumentException e) { return null; }
    }
}
