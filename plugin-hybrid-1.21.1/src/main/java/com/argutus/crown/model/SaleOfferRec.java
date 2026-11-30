package com.argutus.crown.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A charter SALE OFFER (§C12.2, reworked 1.2.8 — shipped-code audit
 * NEW-1). Before 1.2.8 a sale executed in the seller's own act: the
 * seller named a price and the engine withdrew it directly from the
 * buyer's purse or the buyer faction's treasury — the party whose
 * money moved never acted. A sale is now a two-party instrument on
 * the house pattern (Artifacts' ransom, post-fix): the seller OPENS
 * an offer, the offer is stamped with the opener's key, and only the
 * buyer side — a different hand — can accept it. Decline and
 * withdrawal move nothing and leave everything untouched.
 *
 * The seller-side holder identity is snapshotted at open: acceptance
 * re-judges the charter against that snapshot, so an offer whose
 * charter changed hands in the meantime is void, never executable.
 * One OPEN offer per charter: opening a new one voids the old.
 */
public final class SaleOfferRec {
    public String id = "";
    public String charterId = "";
    public String openerKey = "";            // seller player uuid string — stamped at open, never blank on a live offer
    public String sellerName = "";
    public String sellerHolderKind = "PLAYER"; // the charter's holder kind at open (snapshot)
    public UUID sellerHolderPlayer;
    public UUID sellerHolderFaction;
    public String sellerHolderCompany = "";
    public String buyerKind = "PLAYER";      // PLAYER | FACTION
    public UUID buyerPlayer;
    public UUID buyerFaction;
    public String buyerName = "";
    public double price;
    public String status = "OPEN";           // OPEN | ACCEPTED | DECLINED | WITHDRAWN | VOID
    public long openedDay;

    public SaleOfferRec() {}

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id); m.put("charterId", charterId);
        m.put("openerKey", openerKey); m.put("sellerName", sellerName);
        m.put("sellerHolderKind", sellerHolderKind);
        m.put("sellerHolderPlayer", String.valueOf(sellerHolderPlayer));
        m.put("sellerHolderFaction", String.valueOf(sellerHolderFaction));
        m.put("sellerHolderCompany", sellerHolderCompany);
        m.put("buyerKind", buyerKind);
        m.put("buyerPlayer", String.valueOf(buyerPlayer));
        m.put("buyerFaction", String.valueOf(buyerFaction));
        m.put("buyerName", buyerName);
        m.put("price", price); m.put("status", status); m.put("openedDay", openedDay);
        return m;
    }

    public static SaleOfferRec fromMap(Map<String, Object> m) {
        if (m == null || m.get("id") == null) return null;
        SaleOfferRec r = new SaleOfferRec();
        r.id = SubjectRec.str(m.get("id"), "");
        r.charterId = SubjectRec.str(m.get("charterId"), "");
        r.openerKey = SubjectRec.str(m.get("openerKey"), "");
        r.sellerName = SubjectRec.str(m.get("sellerName"), "");
        r.sellerHolderKind = SubjectRec.str(m.get("sellerHolderKind"), "PLAYER");
        r.sellerHolderPlayer = CharterRec.uuidOrNull(m.get("sellerHolderPlayer"));
        r.sellerHolderFaction = CharterRec.uuidOrNull(m.get("sellerHolderFaction"));
        r.sellerHolderCompany = SubjectRec.str(m.get("sellerHolderCompany"), "");
        r.buyerKind = SubjectRec.str(m.get("buyerKind"), "PLAYER");
        r.buyerPlayer = CharterRec.uuidOrNull(m.get("buyerPlayer"));
        r.buyerFaction = CharterRec.uuidOrNull(m.get("buyerFaction"));
        r.buyerName = SubjectRec.str(m.get("buyerName"), "");
        r.price = m.get("price") instanceof Number n ? n.doubleValue() : 0;
        r.status = SubjectRec.str(m.get("status"), "OPEN");
        r.openedDay = SubjectRec.lng(m.get("openedDay"), 0);
        return r;
    }
}
