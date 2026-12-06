package com.argutus.crown.logic;

/**
 * The pure rules of a charter sale offer (1.2.8, shipped-code audit
 * NEW-1) — the two-party consent shape the Artifacts ransom fix
 * established (1.0.8 opener stamp, 1.0.9 fail-closed gate), applied
 * to §C12 charter trading. No Bukkit types: the engine gathers the
 * facts, these functions judge them, and SaleOfferMathTest pins
 * every transition.
 */
public final class SaleOfferMath {
    private SaleOfferMath() {}

    /**
     * Self-answer is impossible, and the gate fails CLOSED: an offer
     * whose opener cannot be identified (blank opener key — no live
     * offer is ever stamped blank, so this is a corrupt record) can
     * be declined or withdrawn but never accepted. The answering
     * hand is the buyer's own player key — for a faction purchase,
     * the leader answering for the treasury is still a hand, and if
     * that hand is the one that opened the offer, it cannot answer
     * it, even wearing the buyer's hat.
     */
    public static boolean acceptRefused(String answererKey, String openerKey) {
        if (openerKey == null || openerKey.isBlank()) return true;
        if (answererKey == null || answererKey.isBlank()) return true;
        return answererKey.equals(openerKey);
    }

    /** Only an OPEN offer can be answered or withdrawn. */
    public static boolean isOpen(String status) { return "OPEN".equals(status); }

    /** A price the engine will write into an offer: finite and non-negative (zero is a gift — it still needs acceptance). */
    public static boolean priceValid(double price) { return Double.isFinite(price) && price >= 0; }

    /**
     * The charter the offer was made over must still be the charter
     * the seller held when they made it: every holder field of the
     * live record must equal the offer's snapshot, or the offer is
     * void — the seller may no longer own what they offered.
     */
    public static boolean holderSnapshotMatches(String snapKind, String snapPlayer, String snapFaction, String snapCompany,
                                                String liveKind, String livePlayer, String liveFaction, String liveCompany) {
        return eq(snapKind, liveKind) && eq(snapPlayer, livePlayer) && eq(snapFaction, liveFaction) && eq(snapCompany, liveCompany);
    }

    private static boolean eq(String a, String b) {
        String x = a == null ? "" : a, y = b == null ? "" : b;
        return x.equals(y);
    }
}
