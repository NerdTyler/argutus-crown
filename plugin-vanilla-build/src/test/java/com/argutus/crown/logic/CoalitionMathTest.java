package com.argutus.crown.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CoalitionMathTest {

    @Test void formsAtAndAboveThreshold() {
        assertTrue(CoalitionMath.shouldForm(50, 50));   // the line itself forms it
        assertTrue(CoalitionMath.shouldForm(87, 50));
        assertFalse(CoalitionMath.shouldForm(49.9, 50));
        assertFalse(CoalitionMath.shouldForm(0, 50));
    }

    @Test void exitsBelowExitThreshold() {
        assertTrue(CoalitionMath.shouldExit(29.9, 30, false));
        assertFalse(CoalitionMath.shouldExit(30, 30, false)); // at the exit line it holds
        assertFalse(CoalitionMath.shouldExit(80, 30, false));
    }

    @Test void resolvedWarAlwaysExits() {
        // The punitive war is done: the coalition dissolves whatever the infamy.
        assertTrue(CoalitionMath.shouldExit(95, 30, true));
        assertTrue(CoalitionMath.shouldExit(0, 30, true));
    }

    @Test void hysteresisBetweenFormAndExit() {
        // Form at 50, exit below 30: between the lines an existing coalition
        // persists while a new one would not form — no flicker.
        assertFalse(CoalitionMath.shouldForm(40, 50));
        assertFalse(CoalitionMath.shouldExit(40, 30, false));
    }
}
