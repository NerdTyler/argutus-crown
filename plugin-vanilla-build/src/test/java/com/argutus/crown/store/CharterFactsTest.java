package com.argutus.crown.store;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 1.2.3 parity pin: the charter public-facts read. The text leg's
 * {@code charters info} has always printed discovery + prospect counts to
 * anyone; the GUI list item and detail header now read the same counts
 * through {@link CrownData#prospectsOf} / {@link CrownData#discoveriesOf},
 * so the prospect filter rule lives in exactly one place — here.
 */
class CharterFactsTest {

    private static CrownData seeded() {
        CrownData d = new CrownData();
        // §C12.5 line shape: "charterId|day|label|world:cx:cz"
        d.prospects.add("CH-1|12|Iron vein|world:3:-2");
        d.prospects.add("CH-1|13|Old ruin|world:4:-2");
        d.prospects.add("CH-2|12|Iron vein|world:-8:9");
        d.prospects.add("CH-12|12|Iron vein|world:0:0");
        return d;
    }

    @Test
    void prospectsOfCountsOnlyTheNamedCharter() {
        CrownData d = seeded();
        assertEquals(2, d.prospectsOf("CH-1").size());
        assertEquals(1, d.prospectsOf("CH-2").size());
        assertEquals(1, d.prospectsOf("CH-12").size());
    }

    @Test
    void prospectsOfRespectsThePipeBoundary() {
        // "CH-1" must not capture CH-12's lines: the filter is id + "|",
        // not a bare prefix.
        CrownData d = seeded();
        assertTrue(d.prospectsOf("CH-1").stream().noneMatch(l -> l.contains("world:0:0")));
    }

    @Test
    void prospectsOfIsEmptyForUnknownCharter() {
        CrownData d = seeded();
        assertTrue(d.prospectsOf("CH-99").isEmpty());
        assertTrue(new CrownData().prospectsOf("CH-1").isEmpty());
    }
}
