package com.argutus.crown.logic;

/**
 * §C12.11 trace: a Surfaces (interface law) primitive — paging both legs share (§C12.11).
 * Pure paging arithmetic for the hub's paginated panels (1.2.4
 * pre-deploy parity fix wave: PD-C1…PD-C7 — no GUI list or picker
 * may silently truncate a collection its text twin prints in full).
 * Every paginated panel slices through these three functions so the
 * page count, the clamped page index and the slice bounds can never
 * drift between panels.
 */
public final class PageMath {
    private PageMath() { }

    /** Pages needed for {@code total} items at {@code perPage} per page (at least 1, even when empty). */
    public static int pageCount(int total, int perPage) {
        if (perPage <= 0) return 1;
        if (total <= 0) return 1;
        return (total + perPage - 1) / perPage;
    }

    /** Clamp a requested page index into the valid range for the collection. */
    public static int clampPage(int page, int total, int perPage) {
        int last = pageCount(total, perPage) - 1;
        if (page < 0) return 0;
        return Math.min(page, last);
    }

    /** First index (inclusive) of {@code page} at {@code perPage} per page. */
    public static int from(int page, int perPage) {
        return Math.max(0, page) * Math.max(1, perPage);
    }

    /** Last index (exclusive) of {@code page} at {@code perPage} per page, capped at {@code total}. */
    public static int to(int page, int perPage, int total) {
        return Math.min(Math.max(0, total), from(page, perPage) + Math.max(1, perPage));
    }
}
