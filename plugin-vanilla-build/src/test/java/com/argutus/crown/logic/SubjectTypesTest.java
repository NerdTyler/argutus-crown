package com.argutus.crown.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 1.2.4 (PD-1): CrownManager.propose validates the subject type
 * against this set — the same three bonds the GUI picker and tab
 * completion have always offered. Before the fix the text leg could
 * store any token (BANANA) verbatim as a bond type.
 */
class SubjectTypesTest {

    @Test
    void theThreeLawfulBondsAreValidInAnyCase() {
        assertTrue(SubjectTypes.isValid("VASSAL"));
        assertTrue(SubjectTypes.isValid("TRIBUTARY"));
        assertTrue(SubjectTypes.isValid("PUPPET"));
        assertTrue(SubjectTypes.isValid("vassal"));
        assertTrue(SubjectTypes.isValid(" Tributary "));
    }

    @Test
    void anythingElseIsRefused() {
        assertFalse(SubjectTypes.isValid("BANANA"));
        assertFalse(SubjectTypes.isValid("VASSALS"));
        assertFalse(SubjectTypes.isValid("UNION"));
        assertFalse(SubjectTypes.isValid(""));
        assertFalse(SubjectTypes.isValid(null));
    }
}
