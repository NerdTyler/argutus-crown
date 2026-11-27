package com.argutus.crown.logic;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class MissionTreesTest {

    private static final Set<String> CONDITIONS = Set.of(
            "CLAIMS", "TREASURY", "CITIZENS", "MEMBERS", "TEMPLES",
            "SUBJECTS", "CORES", "LEGITIMACY", "PRESTIGE", "AGE_DAYS");
    private static final Set<String> REWARDS = Set.of("TREASURY", "PRESTIGE", "LEGITIMACY", "CHIP", "MONUMENT");
    private static final List<String> GOVERNMENTS = List.of(
            "republic", "monarchy", "collective", "theocracy", "technocracy",
            "oligarchy", "feudal", "fascist", "junta", "warband", "anarchist");

    @Test void everyTreeIsShort() {
        // SPEC §C6: SHORT trees, 5-8 nodes — every tree, statehood included.
        for (MissionTrees.Tree t : MissionTrees.allTrees()) {
            assertTrue(t.nodes().size() >= 5 && t.nodes().size() <= 8,
                    t.id() + " has " + t.nodes().size() + " nodes");
        }
        assertEquals(6, MissionTrees.treeFor("statehood").nodes().size());
    }

    @Test void allTreesCoversStatehoodPlusEveryGovernment() {
        List<MissionTrees.Tree> all = MissionTrees.allTrees();
        assertEquals(1 + GOVERNMENTS.size(), all.size());
        Set<String> ids = new HashSet<>();
        for (MissionTrees.Tree t : all) assertTrue(ids.add(t.id()), "duplicate tree id " + t.id());
        assertTrue(ids.contains("statehood"));
        for (String g : GOVERNMENTS) assertTrue(ids.contains(g), "missing tree for " + g);
    }

    @Test void conditionsAndRewardsStayInTheAllowedSets() {
        for (MissionTrees.Tree t : MissionTrees.allTrees()) {
            for (MissionTrees.Node n : t.nodes()) {
                assertTrue(CONDITIONS.contains(n.condition()),
                        t.id() + "/" + n.id() + " condition " + n.condition() + " not allowed");
                assertTrue(REWARDS.contains(n.rewardKind()),
                        t.id() + "/" + n.id() + " reward " + n.rewardKind() + " not allowed");
                assertTrue(n.target() > 0, t.id() + "/" + n.id() + " target must be positive");
                if (n.rewardKind().equals("MONUMENT")) {
                    assertEquals(0.0, n.rewardAmount(), 0.001, "monument reward carries no amount");
                } else {
                    assertTrue(n.rewardAmount() > 0, t.id() + "/" + n.id() + " reward amount must be positive");
                }
                assertFalse(n.name().isBlank());
                assertFalse(n.rewardText().isBlank());
            }
        }
    }

    @Test void nodeIdsUniquePerTree() {
        for (MissionTrees.Tree t : MissionTrees.allTrees()) {
            Set<String> seen = new HashSet<>();
            for (MissionTrees.Node n : t.nodes())
                assertTrue(seen.add(n.id()), "duplicate node id " + n.id() + " in tree " + t.id());
        }
    }

    @Test void noPersonalLaborConditions() {
        // The zero-build guarantee (SPEC §C6): conditions are faction-level
        // facts only. The allowed-set test already enforces this; this pins
        // the intent against the classic offenders by name.
        for (MissionTrees.Tree t : MissionTrees.allTrees()) {
            for (MissionTrees.Node n : t.nodes()) {
                String c = n.condition().toUpperCase();
                assertFalse(c.contains("BLOCK") || c.contains("PLACE") || c.contains("KILL") || c.contains("CRAFT"),
                        t.id() + "/" + n.id() + " smells like personal labor: " + c);
            }
        }
    }

    @Test void treeForResolvesGovernmentsCaseInsensitively() {
        for (String g : GOVERNMENTS) {
            assertEquals(g, MissionTrees.treeFor(g).id());
            assertEquals(g, MissionTrees.treeFor(g.toUpperCase()).id());
        }
    }

    @Test void treeForFallsBackToStatehoodNeverNull() {
        assertEquals("statehood", MissionTrees.treeFor("statehood").id());
        assertEquals("statehood", MissionTrees.treeFor("not-a-government").id());
        assertEquals("statehood", MissionTrees.treeFor("").id());
        assertNotNull(MissionTrees.treeFor(null));
        assertEquals("statehood", MissionTrees.treeFor(null).id());
    }

    @Test void statehoodTreeTeachesTheGame() {
        // found -> charter -> first town -> treasury -> roads/claims -> standing (SPEC §C6).
        List<MissionTrees.Node> n = MissionTrees.treeFor("statehood").nodes();
        assertEquals("CLAIMS", n.get(0).condition());
        assertEquals(1.0, n.get(0).target(), 0.001);
        assertEquals("MEMBERS", n.get(1).condition());
        assertEquals(2.0, n.get(1).target(), 0.001);
        assertEquals("CITIZENS", n.get(2).condition());
        assertEquals(5.0, n.get(2).target(), 0.001);
        assertEquals("TREASURY", n.get(3).condition());
        assertEquals(500.0, n.get(3).target(), 0.001);
        assertEquals("CLAIMS", n.get(4).condition());
        assertEquals(8.0, n.get(4).target(), 0.001);
        assertEquals("LEGITIMACY", n.get(5).condition());
        assertEquals(55.0, n.get(5).target(), 0.001);
    }
}
