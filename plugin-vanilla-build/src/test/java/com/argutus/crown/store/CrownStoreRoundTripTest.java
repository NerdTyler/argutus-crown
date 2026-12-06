package com.argutus.crown.store;

import com.argutus.crown.model.CharterRec;
import com.argutus.crown.model.DiscoveryRec;
import com.argutus.crown.model.SaleOfferRec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 1.2.11 regression: CrownStore.load() must read back EVERY key
 * CrownStore.save() writes. Before this fix load() silently dropped
 * charters, saleOffers, discoveries, casusBelli, prospects,
 * rebatedClaims, warDeclarations, bountyFund, warAssents,
 * archivedCharters and the charter/discovery/saleOffer seq counters —
 * those records vanished on every reboot.
 */
class CrownStoreRoundTripTest {

    private static CrownData populated() {
        CrownData d = new CrownData();
        UUID player = UUID.randomUUID(), faction = UUID.randomUUID(), other = UUID.randomUUID();

        CharterRec c = new CharterRec("CH-7", "GRAND", "FACTION", null, faction, "",
                "world", 10, -4, 6, 100, 160, 3);
        c.state = "ACTIVE";
        d.charters.add(c);

        SaleOfferRec o = new SaleOfferRec();
        o.id = "SO-4"; o.charterId = "CH-7"; o.openerKey = player.toString();
        o.sellerName = "Seller"; o.sellerHolderKind = "FACTION"; o.sellerHolderFaction = faction;
        o.buyerKind = "PLAYER"; o.buyerPlayer = other; o.buyerName = "Buyer";
        o.price = 250.5; o.status = "OPEN"; o.openedDay = 101;
        d.saleOffers.add(o);

        DiscoveryRec disc = new DiscoveryRec();
        disc.id = "D-2"; disc.anchorKey = "world|stronghold|1:2:3"; disc.typeId = "stronghold";
        disc.major = true; disc.world = "world"; disc.ax = 16; disc.ay = 40; disc.az = 48;
        disc.claimKey = "world:1:3"; disc.charterId = "CH-7"; disc.discoverer = player;
        disc.holderKind = "FACTION"; disc.holderFaction = faction; disc.day = 102;
        disc.guests.add(other.toString());
        d.discoveries.add(disc);

        d.casusBelli.add(faction + "|" + other + "|103|forged claim");
        d.prospects.add("CH-7|104|Rich Vein|world:5:6");
        d.rebatedClaims.add(faction + "|world:1:3");
        d.grantWarAssent(other, 100, 107);
        d.archivedCharters.add(other + "|" + faction + "|120|monarchy|CHARTER");
        String pair = faction + "|" + other;
        d.warDeclarations.put(pair, faction + "|1.5|3|99");
        d.bountyFund = 123.75;
        d.charterSeq = 7;
        d.discoverySeq = 8;
        d.saleOfferSeq = 9;
        return d;
    }

    private static void assertAllSurvived(CrownData back) {
        assertEquals(1, back.charters.size(), "charters lost on reload");
        CharterRec c = back.charters.get(0);
        assertEquals("CH-7", c.id);
        assertEquals("GRAND", c.clazz);
        assertEquals(10, c.centerCx);
        assertEquals(-4, c.centerCz);
        assertEquals(160, c.expiryDay);
        assertEquals(3, c.seq);

        assertEquals(1, back.saleOffers.size(), "saleOffers lost on reload");
        SaleOfferRec o = back.saleOffers.get(0);
        assertEquals("SO-4", o.id);
        assertEquals("CH-7", o.charterId);
        assertEquals(250.5, o.price, 0.001);
        assertEquals("OPEN", o.status);

        assertEquals(1, back.discoveries.size(), "discoveries lost on reload");
        DiscoveryRec disc = back.discoveries.get(0);
        assertEquals("D-2", disc.id);
        assertEquals("world|stronghold|1:2:3", disc.anchorKey);
        assertTrue(disc.major);
        assertEquals(1, disc.guests.size());

        assertEquals(1, back.casusBelli.size(), "casusBelli lost on reload");
        assertTrue(back.casusBelli.get(0).contains("forged claim"));
        assertEquals(1, back.prospects.size(), "prospects lost on reload");
        assertTrue(back.prospects.get(0).contains("Rich Vein"));
        assertEquals(1, back.rebatedClaims.size(), "rebatedClaims lost on reload");
        assertEquals(1, back.warAssents.size(), "warAssents lost on reload");
        assertEquals(1, back.archivedCharters.size(), "archivedCharters lost on reload");
        assertEquals(1, back.warDeclarations.size(), "warDeclarations lost on reload");
        assertTrue(back.warDeclarations.values().iterator().next().contains("1.5"));
        assertEquals(123.75, back.bountyFund, 0.001, "bountyFund lost on reload");
        assertEquals(7, back.charterSeq, "charterSeq lost on reload");
        assertEquals(8, back.discoverySeq, "discoverySeq lost on reload");
        assertEquals(9, back.saleOfferSeq, "saleOfferSeq lost on reload");
    }

    @Test
    void everySavedRecordTypeSurvivesReload(@TempDir Path dir) throws Exception {
        CrownStore store = new CrownStore(dir.toFile());
        store.save(populated());
        assertAllSurvived(store.load());
    }

    @Test
    void localRecordsSurviveWhenStandingsSharded(@TempDir Path dir) throws Exception {
        CrownStore store = new CrownStore(dir.toFile());
        CrownData d = populated();
        UUID f = UUID.randomUUID();
        d.prestige.put(f.toString(), 42.0);
        d.standingsMigrated = true;
        store.save(d);
        // §C13 shard split intact: global standings never re-enter crown.yml.
        String yml = Files.readString(new File(dir.toFile(), "crown.yml").toPath());
        assertFalse(yml.contains("prestige:"), "sharded standings must stay out of crown.yml");
        CrownData back = store.load();
        assertTrue(back.standingsMigrated);
        assertAllSurvived(back);
    }
}
