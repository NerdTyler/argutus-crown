package com.argutus.crown.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ClaimMathTest {

    @Test void expiryBoundary() {
        // Renewed day 10, 365-day lifetime: alive on day 374, expired on day 375.
        assertFalse(ClaimMath.expired(10, 374, 365));
        assertTrue(ClaimMath.expired(10, 375, 365));
        assertTrue(ClaimMath.expired(10, 900, 365));
        assertFalse(ClaimMath.expired(10, 10, 365)); // renewed today
    }

    @Test void presenceRenewsWithinRange() {
        assertTrue(ClaimMath.presenceRenews(0, 5));   // the claim itself
        assertTrue(ClaimMath.presenceRenews(5, 5));   // exactly at range
        assertFalse(ClaimMath.presenceRenews(6, 5));
        assertFalse(ClaimMath.presenceRenews(Integer.MAX_VALUE, 5)); // cross-world never renews
    }

    @Test void chunkDistanceSameSpotAndNeighbours() {
        assertEquals(0, ClaimMath.chunkDistance("world:4:4", "world:4:4"));
        assertEquals(1, ClaimMath.chunkDistance("world:4:4", "world:5:4"));
        assertEquals(1, ClaimMath.chunkDistance("world:4:4", "world:4:3"));
    }

    @Test void chunkDistanceIsChebyshev() {
        // Diagonal counts as the larger leg, not the sum: (0,0)->(3,7) is 7, not 10.
        assertEquals(7, ClaimMath.chunkDistance("world:0:0", "world:3:7"));
        assertEquals(7, ClaimMath.chunkDistance("world:3:7", "world:0:0")); // symmetric
        assertEquals(5, ClaimMath.chunkDistance("world:-2:-2", "world:3:2")); // negatives fine
    }

    @Test void chunkDistanceCrossWorldIsInfinite() {
        assertEquals(Integer.MAX_VALUE, ClaimMath.chunkDistance("world:0:0", "world_nether:0:0"));
        assertEquals(Integer.MAX_VALUE, ClaimMath.chunkDistance("world_the_end:9:9", "world:9:9"));
    }

    @Test void chunkDistanceMalformedIsInfinite() {
        assertEquals(Integer.MAX_VALUE, ClaimMath.chunkDistance("garbage", "world:0:0"));
        assertEquals(Integer.MAX_VALUE, ClaimMath.chunkDistance("world:0:0", "garbage"));
        assertEquals(Integer.MAX_VALUE, ClaimMath.chunkDistance("world:0", "world:0:0"));     // missing leg
        assertEquals(Integer.MAX_VALUE, ClaimMath.chunkDistance("world:a:b", "world:0:0"));   // non-numeric
        assertEquals(Integer.MAX_VALUE, ClaimMath.chunkDistance("world:0:0:0", "world:0:0")); // extra segment
        assertEquals(Integer.MAX_VALUE, ClaimMath.chunkDistance(null, "world:0:0"));
        assertEquals(Integer.MAX_VALUE, ClaimMath.chunkDistance("world:0:0", null));
        assertEquals(Integer.MAX_VALUE, ClaimMath.chunkDistance(":0:0", "world:0:0"));        // empty world
    }

    @Test void expiryComposesWithPresence() {
        // A claim renewed by a holding 3 chunks away (within 5) is not expired the next day.
        int d = ClaimMath.chunkDistance("world:10:10", "world:13:12");
        assertEquals(3, d);
        assertTrue(ClaimMath.presenceRenews(d, 5));
        assertFalse(ClaimMath.expired(100, 101, 365));
    }
}
