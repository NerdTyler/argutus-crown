package com.argutus.crown.store;

import com.argutus.crown.model.ClaimRec;
import com.argutus.crown.model.OccupationRec;
import com.argutus.crown.model.SubjectRec;
import com.argutus.crown.model.UnionRec;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** CrownData map codec round-trip + the legitimacy ledger helpers. */
class CrownDataCodecTest {

    @Test
    void roundTripPreservesRecords() {
        CrownData d = new CrownData();
        UUID sub = UUID.randomUUID(), over = UUID.randomUUID();
        d.subjects.add(new SubjectRec(sub, over, "VASSAL", "DIPLOMACY", 10, 37.5));
        d.claims.add(new ClaimRec("C-1", over, sub, "world:3:-2", "HOLY", 12));
        d.occupations.add(new OccupationRec("world:3:-2", over, sub, 0.6, 11));
        d.unions.add(new UnionRec(over, sub, "Queen Aelfgith", 9));
        d.exhaustion.put(sub.toString(), 42.5);
        d.prestige.put(over.toString(), 7.0);
        d.claimChips.put(over.toString(), 2);
        d.lastDailyDate = "2026-11-27";
        d.catchUpDone = true;
        d.claimSeq = 5;

        CrownData back = CrownData.fromMap(d.toMap());
        assertEquals(1, back.subjects.size());
        assertEquals("VASSAL", back.subjects.get(0).type);
        assertEquals(37.5, back.subjects.get(0).tributeDaily, 0.001);
        assertEquals(sub, back.subjectOf(sub).subject);
        assertEquals(over, back.subjectOf(sub).overlord);
        assertEquals(1, back.claimsOf(over).size());
        assertEquals("world:3:-2", back.occupationAt("world:3:-2").claimKey);
        assertEquals(0.6, back.occupationAt("world:3:-2").foreignness, 0.001);
        assertEquals("Queen Aelfgith", back.unionInvolving(sub).sovereignName);
        assertEquals(42.5, back.exhaustion.get(sub.toString()), 0.001);
        assertEquals(2, back.claimChips.get(over.toString()));
        assertEquals("2026-11-27", back.lastDailyDate);
        assertTrue(back.catchUpDone);
        assertEquals(5, back.claimSeq);
    }

    @Test
    void legitimacyLedgerParsesAndCausesRender() {
        CrownData d = new CrownData();
        UUID f = UUID.randomUUID();
        d.addLegitimacyEvent(f, 100, 6, "VICTORY", "war against Somebody ended in victory");
        d.addLegitimacyEvent(f, 107, -4, "PRETENDER", "A Rival presses a rival claim");
        var events = d.legitimacyEventsOf(f);
        assertEquals(2, events.size());
        assertEquals(6, events.get(0).delta(), 0.001);
        assertEquals(100, events.get(0).day());
        var causes = d.legitimacyCausesOf(f, 5);
        assertEquals(2, causes.size());
        assertTrue(causes.get(0).contains("PRETENDER")); // newest first
        // Another faction's events never leak in.
        assertEquals(0, d.legitimacyEventsOf(UUID.randomUUID()).size());
    }

    @Test
    void missionStateRoundTrips() {
        CrownData d = new CrownData();
        UUID f = UUID.randomUUID();
        d.setMissionState(f, "statehood", List.of("found", "charter"));
        assertEquals("statehood", d.missionTreeOf(f));
        assertEquals(List.of("found", "charter"), d.missionDoneOf(f));
        CrownData back = CrownData.fromMap(d.toMap());
        assertEquals("statehood", back.missionTreeOf(f));
        assertEquals(2, back.missionDoneOf(f).size());
    }
}
