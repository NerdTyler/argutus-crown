package com.argutus.crown.logic;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 10 seam consumption: the Blockades exhaustion term, the Letters
 * §L7.2 verdict consumption, the priced legitimacy event classes
 * (Artifacts/Factions/Companies appends), and the reflection contract
 * every sibling probes — pinned by name and signature.
 */
class Phase10SeamsTest {

    // ---- Blockades term (trailing blockadePressure parameter) ----

    @Test void blockadeTermAddsPressureTimesRate() {
        double base = ExhaustionMath.accrue(10, 2, 0, 1.5, 0, 0.5, 100);
        double pressured = ExhaustionMath.accrue(10, 2, 0, 1.5, 0, 0.5, 100, 0.8, 1.0);
        assertEquals(base + 0.8, pressured, 0.001);
        double half = ExhaustionMath.accrue(10, 2, 0, 1.5, 0, 0.5, 100, 0.8, 0.5);
        assertEquals(base + 0.4, half, 0.001);
    }

    @Test void blockadeAbsenceIsExactlyTheOldBehaviour() {
        // Pressure 0 (Blockades absent / no data) contributes nothing,
        // and the 7-arg form is byte-identical to the 9-arg at 0.
        assertEquals(ExhaustionMath.accrue(10, 2, 3, 1.5, 4, 0.5, 100),
                ExhaustionMath.accrue(10, 2, 3, 1.5, 4, 0.5, 100, 0.8, 0.0), 0.001);
        // Out-of-range pressure is clamped, never negative, never > 1.
        assertEquals(ExhaustionMath.accrue(10, 2, 0, 0, 0, 0, 100, 0.8, 1.0),
                ExhaustionMath.accrue(10, 2, 0, 0, 0, 0, 100, 0.8, 7.5), 0.001);
        assertEquals(ExhaustionMath.accrue(10, 2, 0, 0, 0, 0, 100),
                ExhaustionMath.accrue(10, 2, 0, 0, 0, 0, 100, 0.8, -2.0), 0.001);
    }

    // ---- Letters §L7.2 verdict consumption ----

    @Test void declarationVerdictParsing() {
        var v = ExhaustionMath.parseDeclarationBonus("4|0.5|3|true");
        assertEquals(4.0, v.legitimacy(), 0.001);
        assertEquals(0.5, v.factor(), 0.001);
        assertEquals(3, v.days());
        assertTrue(v.sanction());
        // R61: a guaranteed channel earns the EMPTY package.
        var empty = ExhaustionMath.parseDeclarationBonus("0|1.0|0|false");
        assertEquals(1.0, empty.factor(), 0.001);
        assertEquals(0, empty.days());
        // Garbage / absent Letters reads as the empty package, never an error.
        assertEquals(ExhaustionMath.DeclarationVerdict.EMPTY, ExhaustionMath.parseDeclarationBonus(null));
        assertEquals(ExhaustionMath.DeclarationVerdict.EMPTY, ExhaustionMath.parseDeclarationBonus("nonsense"));
        assertEquals(ExhaustionMath.DeclarationVerdict.EMPTY, ExhaustionMath.parseDeclarationBonus("1|0|3|x"));
    }

    @Test void declarationFactorAppliesOnlyInsideTheWindow() {
        // ×0.5 for the first 3 war days (days 0,1,2), then full accrual.
        assertEquals(0.5, ExhaustionMath.declarationFactor(0, 0.5, 3), 0.001);
        assertEquals(0.5, ExhaustionMath.declarationFactor(2, 0.5, 3), 0.001);
        assertEquals(1.0, ExhaustionMath.declarationFactor(3, 0.5, 3), 0.001);
        assertEquals(1.0, ExhaustionMath.declarationFactor(30, 0.5, 3), 0.001);
        assertEquals(1.0, ExhaustionMath.declarationFactor(0, 1.0, 0), 0.001); // empty package
        // Scaling touches the day's delta, never the standing score.
        assertEquals(11.0, ExhaustionMath.scaleAccrual(10, 12, 0.5), 0.001);
        assertEquals(12.0, ExhaustionMath.scaleAccrual(10, 12, 1.0), 0.001);
    }

    // ---- priced legitimacy event classes (the append API's closed set) ----

    @Test void legitimacyEventPricing() {
        assertEquals(-6.0, LegitimacyEvents.price("TRADITION_REPUDIATED", Map.of()), 0.001);
        assertEquals(4.0, LegitimacyEvents.price("REGALIA_ENTHRONED", Map.of()), 0.001);
        assertEquals(5.0, LegitimacyEvents.price("REGALIA_CAPTURED", Map.of()), 0.001);
        assertEquals(3.0, LegitimacyEvents.price("RELIC_ENSHRINED", Map.of()), 0.001);
        assertEquals(-8.0, LegitimacyEvents.price("SOVEREIGN_DEFAULT", Map.of()), 0.001);
        assertEquals(2.0, LegitimacyEvents.price("DISCOVERY", Map.of()), 0.001);
        // Crown's config prices its own domain: overrides win.
        assertEquals(-10.0, LegitimacyEvents.price("TRADITION_REPUDIATED", Map.of("TRADITION_REPUDIATED", -10.0)), 0.001);
        // Unknown classes are refused (NaN) — the closed set is the anti-grind wall.
        assertTrue(Double.isNaN(LegitimacyEvents.price("FREE_LEGITIMACY", Map.of())));
        assertFalse(LegitimacyEvents.known("FREE_LEGITIMACY"));
        assertTrue(LegitimacyEvents.known("tradition_repudiated")); // case-insensitive filing
    }

    // ---- Companies §18.8 theater consumption ----

    @Test void crownEventLineParsing() {
        String[] parsed = LegitimacyEvents.parseCrownEventLine(
                "CROWN_EVENT|type=sovereign_default|faction=Argutus|detail=Loan default posted to the legitimacy ledger (section 18.8)");
        assertNotNull(parsed);
        assertEquals("Argutus", parsed[0]);
        assertTrue(parsed[1].contains("Loan default"));
        // Justice's COMPANY_EVENT pattern is NOT Crown's to consume.
        assertNull(LegitimacyEvents.parseCrownEventLine(
                "COMPANY_EVENT|type=grievance|company=-|actor=-|detail=Creditor grievance flag raised against Argutus"));
        assertNull(LegitimacyEvents.parseCrownEventLine("CROWN_EVENT|type=capital_waiver|faction=Argutus|detail=x"));
        assertNull(LegitimacyEvents.parseCrownEventLine("CROWN_EVENT|type=sovereign_default|detail=no faction named"));
        assertNull(LegitimacyEvents.parseCrownEventLine(null));
    }

    // ---- the reflection contract (what the siblings actually probe) ----

    @Test void siblingProbeSignaturesExist() throws Exception {
        Class<?> plugin = Class.forName("com.argutus.crown.ArgutusCrown");
        Class<?> manager = Class.forName("com.argutus.crown.CrownManager");
        // Artifacts + Factions probe the PLUGIN for (UUID, String, String):
        for (Class<?> c : new Class<?>[]{plugin, manager}) {
            assertNotNull(c.getMethod("recordLegitimacyEvent", UUID.class, String.class, String.class), c.getSimpleName());
            assertNotNull(c.getMethod("appendLegitimacyEvent", UUID.class, String.class, String.class), c.getSimpleName());
            assertNotNull(c.getMethod("recordCrownEvent", UUID.class, String.class, String.class), c.getSimpleName());
        }
        // Factions' manager fallback (adminLegitimacyEvent) stays intact:
        assertNotNull(manager.getMethod("adminLegitimacyEvent", UUID.class, double.class, String.class));
        // Schemes probes the MANAGER for its four writes:
        assertEquals(String.class, manager.getMethod("createFabricatedClaim",
                UUID.class, UUID.class, String.class, String.class).getReturnType());
        assertNotNull(manager.getMethod("mintFabricatedClaim", UUID.class, UUID.class, String.class, String.class));
        assertNotNull(manager.getMethod("fileLegitimacyEvent", UUID.class, String.class, double.class));
        assertNotNull(manager.getMethod("addLegitimacyEvent", UUID.class, String.class, double.class));
        assertNotNull(manager.getMethod("destroyClaim", String.class));
        assertNotNull(manager.getMethod("removeClaim", String.class));
        assertNotNull(manager.getMethod("voidClaim", String.class));
        assertNotNull(manager.getMethod("grantCasusBelli", UUID.class, UUID.class, String.class));
        assertNotNull(manager.getMethod("addCasusBelli", UUID.class, UUID.class, String.class));
        assertNotNull(manager.getMethod("recordCasusBelli", UUID.class, UUID.class, String.class));
        assertNotNull(manager.getMethod("grantAnnexationCasusBelli", UUID.class, UUID.class, String.class));
        assertNotNull(manager.getMethod("fileTraditionRepudiated", UUID.class, String.class));
        // Schemes' read path stays:
        assertNotNull(plugin.getMethod("legitimacyOf", UUID.class));
        assertNotNull(manager.getMethod("data"));
        // Companies consumption + §C12 fund read:
        assertNotNull(plugin.getMethod("consumeCrownEventLine", String.class));
        assertNotNull(manager.getMethod("consumeCrownEventLine", String.class));
        assertNotNull(manager.getMethod("recordSovereignDefault", UUID.class, String.class));
    }
}
