package com.argutus.crown.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 1.2.4 (PD-C1…PD-C7): the hub's paginated panels all slice through
 * PageMath — pin the arithmetic so no panel can drift back into a
 * silent hard cap: every index of every collection stays reachable.
 */
class PageMathTest {

    @Test
    void pageCountRoundsUpAndNeverDropsToZero() {
        assertEquals(1, PageMath.pageCount(0, 42));
        assertEquals(1, PageMath.pageCount(1, 42));
        assertEquals(1, PageMath.pageCount(42, 42));
        assertEquals(2, PageMath.pageCount(43, 42));
        assertEquals(2, PageMath.pageCount(84, 42));
        assertEquals(3, PageMath.pageCount(85, 42));
        assertEquals(1, PageMath.pageCount(10, 0));
    }

    @Test
    void clampPageStaysInsideTheCollection() {
        assertEquals(0, PageMath.clampPage(-3, 100, 42));
        assertEquals(0, PageMath.clampPage(0, 100, 42));
        assertEquals(2, PageMath.clampPage(99, 100, 42));
        assertEquals(0, PageMath.clampPage(5, 0, 42));
    }

    @Test
    void slicesTileTheWholeCollectionWithNoGapAndNoOverlap() {
        int total = 100, per = 42;
        int covered = 0;
        for (int pg = 0; pg < PageMath.pageCount(total, per); pg++) {
            assertEquals(covered, PageMath.from(pg, per));
            covered = PageMath.to(pg, per, total);
        }
        assertEquals(total, covered);
        // A single full page and an empty collection both slice to themselves.
        assertEquals(42, PageMath.to(0, 42, 42));
        assertEquals(0, PageMath.to(0, 42, 0));
    }
}
