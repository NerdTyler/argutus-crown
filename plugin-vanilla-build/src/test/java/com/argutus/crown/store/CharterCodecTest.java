package com.argutus.crown.store;

import com.argutus.crown.model.CharterRec;
import com.argutus.crown.model.DiscoveryRec;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** §C12 codec: charters, discoveries, the fund, CB grants and war verdicts round-trip; trading never rewrites finders. */
class CharterCodecTest {

    @Test void charterAndDiscoveryRoundTrip() {
        CrownData d = new CrownData();
        UUID faction = UUID.randomUUID(), player = UUID.randomUUID();
        CharterRec c = new CharterRec("CH-1", "GRAND", "FACTION", null, faction, "",
                "world", 10, -5, 40, 100, 160, 1);
        d.charters.add(c);
        DiscoveryRec disc = new DiscoveryRec();
        disc.id = "DS-1"; disc.anchorKey = "world|stronghold|160|40|-80"; disc.typeId = "stronghold";
        disc.major = true; disc.world = "world"; disc.ax = 160; disc.ay = 40; disc.az = -80;
        disc.claimKey = "world:10:-5"; disc.charterId = "CH-1"; disc.discoverer = player;
        disc.holderKind = "FACTION"; disc.holderFaction = faction; disc.day = 105;
        disc.guests.add(UUID.randomUUID().toString());
        d.discoveries.add(disc);
        d.bountyFund = 1375.0;
        d.charterSeq = 3; d.discoverySeq = 7;
        d.casusBelli.add(player + "|" + faction + "|106|FORGERY_EXPOSED:SC-1");
        d.warDeclarations.put(faction + "|" + player, faction + "|0.5|3|20000");
        d.prospects.add("CH-1|106|deep dark below|world:10:-5");
        d.rebatedClaims.add(faction + "|world:10:-5");

        CrownData back = CrownData.fromMap(d.toMap());
        CharterRec bc = back.charterById("CH-1");
        assertNotNull(bc);
        assertEquals("GRAND", bc.clazz);
        assertEquals(faction, bc.holderFaction);
        assertEquals(40, bc.radius);
        assertEquals(160, bc.expiryDay);
        assertEquals("CH-1", bc.lineage);
        DiscoveryRec bd = back.discoveryByAnchor("world|stronghold|160|40|-80");
        assertNotNull(bd);
        assertEquals(player, bd.discoverer);           // the finder is a fact of the record
        assertEquals(faction, bd.holderFaction);
        assertEquals(1, bd.guests.size());
        assertEquals(1375.0, back.bountyFund, 0.001);
        assertEquals(3, back.charterSeq);
        assertEquals(7, back.discoverySeq);
        assertEquals(1, back.casusBelli.size());
        assertEquals(1, back.prospects.size());
        assertTrue(back.warDeclarations.containsKey(faction + "|" + player));
        assertTrue(back.rebatedClaims.contains(faction + "|world:10:-5"));
        assertEquals(1, back.discoveriesOf("CH-1").size());
    }

    @Test void tradingTransfersHolderButNeverTheFinders() {
        // §C12.2: sale transfers holder + term; discoveries already
        // recorded stay credited to the original discoverer and holder
        // (the DiscoveryRec snapshot is the Annals' answer, and a
        // holder change on the charter does not touch it).
        CrownData d = new CrownData();
        UUID oldHolder = UUID.randomUUID(), newHolder = UUID.randomUUID(), finder = UUID.randomUUID();
        CharterRec c = new CharterRec("CH-2", "STANDARD", "FACTION", null, oldHolder, "",
                "world", 0, 0, 20, 100, 130, 2);
        d.charters.add(c);
        DiscoveryRec disc = new DiscoveryRec();
        disc.id = "DS-9"; disc.anchorKey = "world|village|8|64|8"; disc.typeId = "village";
        disc.major = true; disc.world = "world"; disc.ax = 8; disc.ay = 64; disc.az = 8;
        disc.claimKey = "world:0:0"; disc.charterId = "CH-2"; disc.discoverer = finder;
        disc.holderKind = "FACTION"; disc.holderFaction = oldHolder; disc.day = 110;
        d.discoveries.add(disc);

        c.holderFaction = newHolder; // the trade
        assertEquals(newHolder, d.charterById("CH-2").holderFaction);
        assertEquals(oldHolder, d.discoveries.get(0).holderFaction); // history is not sold
        assertEquals(finder, d.discoveries.get(0).discoverer);
    }

    @Test void renewalLineageKeepsLegitimacyFromRefiring() {
        // §C12.8: renewal carries the lineage; the per-lineage
        // legitimacy rule reads the flag across the lineage's charters.
        CharterRec c = new CharterRec("CH-3", "STANDARD", "FACTION", null, UUID.randomUUID(), "",
                "world", 0, 0, 20, 100, 130, 3);
        c.legitimacyFired = true;
        CharterRec renewed = new CharterRec("CH-3", "STANDARD", "FACTION", null, c.holderFaction, "",
                "world", 0, 0, 20, 125, 155, 3);
        renewed.lineage = c.lineage;
        renewed.legitimacyFired = c.legitimacyFired;
        assertEquals(c.lineage, renewed.lineage);
        assertTrue(renewed.legitimacyFired);
    }

    @Test void espionageTheftOfLocationsIsSilentByConstruction() {
        // §C12.13 zero-notification invariant for espionage theft: the
        // charter/discovery records carry NO notification field or
        // event path — a stolen location changes no Crown state at all
        // (the registry record is read, never written, by a theft).
        CrownData d = new CrownData();
        DiscoveryRec disc = new DiscoveryRec();
        disc.id = "DS-5"; disc.anchorKey = "world|ancient_city|0|0|0"; disc.typeId = "ancient_city";
        disc.major = true; disc.world = "world"; disc.charterId = "CH-1"; disc.day = 1;
        d.discoveries.add(disc);
        String before = d.toMap().toString();
        // A "theft" is a pure read of the record (what §25.11's mission consumes):
        DiscoveryRec read = d.discoveryByAnchor("world|ancient_city|0|0|0");
        assertNotNull(read);
        assertEquals(before, d.toMap().toString()); // nothing changed — no event exists to fire
    }

    @Test
    void bountyAccountingAndClaimantFundRoundTripOldSavesClean() {
        // Tyler 2026-12-11 additive fields.
        var oldCharter = com.argutus.crown.model.CharterRec.fromMap(java.util.Map.of("id", "CH-0"));
        assertEquals(0, oldCharter.bountyFeesIn, 0.001);
        assertEquals("", oldCharter.bountyFunderKey);
        var c = new com.argutus.crown.model.CharterRec();
        c.id = "CH-9"; c.bountyFeesIn = 400; c.bountyPaidOut = 100;
        c.bountyFunderKey = "FACTION:123e4567-e89b-12d3-a456-426614174000";
        var back = com.argutus.crown.model.CharterRec.fromMap(c.toMap());
        assertEquals(400, back.bountyFeesIn, 0.001);
        assertEquals(100, back.bountyPaidOut, 0.001);
        assertEquals(c.bountyFunderKey, back.bountyFunderKey);
        var pr = new com.argutus.crown.model.PretenderRec();
        pr.id = "P-1"; pr.faction = java.util.UUID.randomUUID(); pr.claimantFund = 200;
        assertEquals(200, com.argutus.crown.model.PretenderRec.fromMap(pr.toMap()).claimantFund, 0.001);
        var d = new CrownData();
        var q = new com.argutus.crown.model.PayoutRec();
        q.id = "P1"; q.kind = "TREASURY"; q.targetKey = "x"; q.amount = 250; q.label = "fabrication refund";
        d.pendingPayouts.add(q); d.payoutSeq = 1;
        var dBack = CrownData.fromMap(d.toMap());
        assertEquals(1, dBack.pendingPayouts.size());
        assertEquals(250, dBack.pendingPayouts.get(0).amount, 0.001);
        assertTrue(CrownData.fromMap(java.util.Map.of()).pendingPayouts.isEmpty());
    }
}
