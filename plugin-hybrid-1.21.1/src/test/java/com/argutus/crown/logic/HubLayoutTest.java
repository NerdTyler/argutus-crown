package com.argutus.crown.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 1.2.6 GUI-flow fix pin (audit L1): the Discovery detail panel's
 * purchase no longer sits on the Back slot. In 1.2.5 buyclaim was
 * placed at slot 22 of a 27-slot panel — exactly {@code backSlot(27)}
 * — overwriting the Back arrow for the charter holder, the panel's
 * only audience.
 */
class HubLayoutTest {

    @Test void backSlotIsFiveFromTheEnd() {
        assertEquals(22, HubLayout.backSlot(27));
        assertEquals(49, HubLayout.backSlot(54));
    }

    @Test void discoveryActionsNeverCollideWithBack() {
        int back = HubLayout.backSlot(27);
        assertNotEquals(back, HubLayout.DISCOVERY_BUYCLAIM_SLOT,
                "buyclaim must never overwrite the Back arrow again");
        assertNotEquals(back, HubLayout.DISCOVERY_RELEASE_SLOT);
        assertNotEquals(HubLayout.DISCOVERY_RELEASE_SLOT, HubLayout.DISCOVERY_BUYCLAIM_SLOT);
        assertTrue(HubLayout.DISCOVERY_BUYCLAIM_SLOT >= 0 && HubLayout.DISCOVERY_BUYCLAIM_SLOT < 27);
        assertTrue(HubLayout.DISCOVERY_RELEASE_SLOT >= 0 && HubLayout.DISCOVERY_RELEASE_SLOT < 27);
    }

    @Test void confirmButtonsNeverCollideWithBack() {
        int back = HubLayout.backSlot(27);
        assertNotEquals(HubLayout.CONFIRM_YES_SLOT, HubLayout.CONFIRM_NO_SLOT);
        assertNotEquals(back, HubLayout.CONFIRM_YES_SLOT);
        assertNotEquals(back, HubLayout.CONFIRM_NO_SLOT);
    }
}
