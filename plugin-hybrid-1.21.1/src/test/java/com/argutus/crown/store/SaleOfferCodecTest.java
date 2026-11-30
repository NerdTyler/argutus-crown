package com.argutus.crown.store;

import com.argutus.crown.model.SaleOfferRec;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 1.2.8 (audit NEW-1): sale offers round-trip through the Crown
 * codec whole — opener stamp, holder snapshot, buyer side, price,
 * status — and the data lookups the surfaces share behave.
 */
class SaleOfferCodecTest {

    @Test void saleOfferRoundTrips() {
        CrownData d = new CrownData();
        UUID seller = UUID.randomUUID(), sellerFaction = UUID.randomUUID(), buyerFaction = UUID.randomUUID();
        SaleOfferRec o = new SaleOfferRec();
        o.id = "SO-1"; o.charterId = "CH-7";
        o.openerKey = seller.toString(); o.sellerName = "Seller";
        o.sellerHolderKind = "FACTION"; o.sellerHolderFaction = sellerFaction;
        o.buyerKind = "FACTION"; o.buyerFaction = buyerFaction; o.buyerName = "Buyers";
        o.price = 425.0; o.status = "OPEN"; o.openedDay = 123;
        d.saleOffers.add(o);
        d.saleOfferSeq = 1;

        CrownData back = CrownData.fromMap(d.toMap());
        SaleOfferRec bo = back.saleOfferById("SO-1");
        assertNotNull(bo);
        assertEquals("CH-7", bo.charterId);
        assertEquals(seller.toString(), bo.openerKey);   // the stamp the self-answer gate reads
        assertEquals("FACTION", bo.sellerHolderKind);
        assertEquals(sellerFaction, bo.sellerHolderFaction);
        assertNull(bo.sellerHolderPlayer);
        assertEquals("FACTION", bo.buyerKind);
        assertEquals(buyerFaction, bo.buyerFaction);
        assertEquals("Buyers", bo.buyerName);
        assertEquals(425.0, bo.price, 0.001);
        assertEquals("OPEN", bo.status);
        assertEquals(123, bo.openedDay);
        assertEquals(1, back.saleOfferSeq);
        assertSame(bo, back.openOfferFor("CH-7"));
    }

    @Test void openOfferForFindsOnlyTheOpenOne() {
        CrownData d = new CrownData();
        SaleOfferRec closed = new SaleOfferRec();
        closed.id = "SO-1"; closed.charterId = "CH-1"; closed.status = "DECLINED";
        d.saleOffers.add(closed);
        assertNull(d.openOfferFor("CH-1"));
        SaleOfferRec open = new SaleOfferRec();
        open.id = "SO-2"; open.charterId = "CH-1"; open.status = "OPEN";
        d.saleOffers.add(open);
        assertSame(open, d.openOfferFor("CH-1"));
        assertNull(d.openOfferFor("CH-99"));
        assertNull(d.saleOfferById("SO-99"));
    }

    @Test void pre128StoresLoadWithoutOffers() {
        // A crown.yml written by 1.2.7 has no saleOffers key at all:
        // the load must come up empty, not fail.
        CrownData back = CrownData.fromMap(new CrownData().toMap());
        assertTrue(back.saleOffers.isEmpty());
        assertEquals(0, back.saleOfferSeq);
    }
}
