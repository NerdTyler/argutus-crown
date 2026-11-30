package com.argutus.crown.logic;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 1.2.8 (shipped-code audit NEW-1): the charter sale consent rules.
 * A sale takes two hands — the opener can never be the answerer,
 * the gate fails closed on an unidentifiable opener, and an offer
 * whose charter changed hands since it was made is void.
 */
class SaleOfferMathTest {

    private final String opener = UUID.randomUUID().toString();
    private final String buyer = UUID.randomUUID().toString();

    @Test void theBuyerMayAnswer() {
        assertFalse(SaleOfferMath.acceptRefused(buyer, opener));
    }

    @Test void theOpenerMayNeverAnswerTheirOwnOffer() {
        // The core of NEW-1: before 1.2.8 the seller's act WAS the
        // sale; now even the buyer faction's leader is refused when
        // the answering hand is the hand that opened the offer.
        assertTrue(SaleOfferMath.acceptRefused(opener, opener));
    }

    @Test void aBlankOpenerFailsClosed() {
        // No live offer is ever stamped blank — a record that lost
        // its opener can be declined or withdrawn, never accepted
        // (the Artifacts 1.0.9 fail-closed rule).
        assertTrue(SaleOfferMath.acceptRefused(buyer, ""));
        assertTrue(SaleOfferMath.acceptRefused(buyer, null));
        assertTrue(SaleOfferMath.acceptRefused("", opener));
        assertTrue(SaleOfferMath.acceptRefused(null, opener));
    }

    @Test void onlyAnOpenOfferCanBeAnswered() {
        assertTrue(SaleOfferMath.isOpen("OPEN"));
        for (String s : new String[]{"ACCEPTED", "DECLINED", "WITHDRAWN", "VOID", "", null})
            assertFalse(SaleOfferMath.isOpen(s), s);
    }

    @Test void pricesMustBeFiniteAndNonNegative() {
        assertTrue(SaleOfferMath.priceValid(0));        // a gift still needs acceptance
        assertTrue(SaleOfferMath.priceValid(250.5));
        assertFalse(SaleOfferMath.priceValid(-1));
        assertFalse(SaleOfferMath.priceValid(Double.NaN));
        assertFalse(SaleOfferMath.priceValid(Double.POSITIVE_INFINITY));
    }

    @Test void theHolderSnapshotMustMatchTheLiveCharter() {
        String p = UUID.randomUUID().toString(), f = UUID.randomUUID().toString();
        assertTrue(SaleOfferMath.holderSnapshotMatches("FACTION", "null", f, "",
                "FACTION", "null", f, ""));
        assertTrue(SaleOfferMath.holderSnapshotMatches("PLAYER", p, "null", "",
                "PLAYER", p, "null", ""));
        // Any drift — kind, player, faction, company — voids the offer.
        assertFalse(SaleOfferMath.holderSnapshotMatches("PLAYER", p, "null", "",
                "FACTION", "null", f, ""));
        assertFalse(SaleOfferMath.holderSnapshotMatches("FACTION", "null", f, "",
                "FACTION", "null", UUID.randomUUID().toString(), ""));
        assertFalse(SaleOfferMath.holderSnapshotMatches("COMPANY", p, f, "ACME",
                "COMPANY", p, f, "OTHER"));
        // Null and blank read as the same absence (codec round-trip).
        assertTrue(SaleOfferMath.holderSnapshotMatches("PLAYER", null, null, null,
                "PLAYER", "", "", ""));
    }
}
