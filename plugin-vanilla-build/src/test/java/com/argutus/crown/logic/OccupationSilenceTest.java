package com.argutus.crown.logic;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * §C8 invariant, enforced structurally: the occupation math surface has
 * NO Bukkit types anywhere in its signatures — no Player, no CommandSender,
 * nothing that could carry a notification. Occupation can move numbers
 * only; it cannot speak. (The manager's advanceOccupations likewise takes
 * only data + derived inputs.)
 */
class OccupationSilenceTest {

    @Test
    void occupationMathCannotNotify() {
        for (Method m : OccupationMath.class.getDeclaredMethods()) {
            assertFalse(m.getReturnType().getName().startsWith("org.bukkit"),
                    "OccupationMath." + m.getName() + " returns a Bukkit type");
            for (Class<?> param : m.getParameterTypes())
                assertFalse(param.getName().startsWith("org.bukkit"),
                        "OccupationMath." + m.getName() + " takes a Bukkit type: " + param.getName());
        }
        assertTrue(OccupationMath.class.getDeclaredFields().length == 0,
                "OccupationMath must stay stateless pure math");
    }
}
