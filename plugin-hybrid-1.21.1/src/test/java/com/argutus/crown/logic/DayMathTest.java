package com.argutus.crown.logic;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 1.2.1 (MED-14): the Crown day rolls at 04:00 America/Detroit, not UTC midnight. */
class DayMathTest {
    private static final ZoneId DETROIT = ZoneId.of("America/Detroit");
    private static final LocalTime RESET = LocalTime.of(4, 0);

    private static long day(String isoInstant) {
        return DayMath.epochDay(Instant.parse(isoInstant), DETROIT, RESET);
    }

    @Test void beforeResetBelongsToPreviousDetroitDay() {
        // 2026-11-28T08:30Z = 03:30 EST Nov 28 -> still the Nov 27 Crown day.
        assertEquals(LocalDate.of(2026, 11, 27).toEpochDay(), day("2026-11-28T08:30:00Z"));
    }

    @Test void atResetStartsTheNewDetroitDay() {
        // 2026-11-28T09:00Z = 04:00 EST Nov 28 -> Nov 28 Crown day.
        assertEquals(LocalDate.of(2026, 11, 28).toEpochDay(), day("2026-11-28T09:00:00Z"));
    }

    @Test void eveningDetroitIsSameCrownDayNotUtcNext() {
        // 2026-11-29T01:00Z = 20:00 EST Nov 28 -> Nov 28 (UTC epoch-day would say Nov 29).
        assertEquals(LocalDate.of(2026, 11, 28).toEpochDay(), day("2026-11-29T01:00:00Z"));
    }

    @Test void endOfDayMillisIsResetNextDayMinusOne() {
        long d = LocalDate.of(2026, 11, 28).toEpochDay();
        long end = DayMath.endOfDayMillis(d);
        assertEquals(d, DayMath.epochDayOfMillis(end));
        assertEquals(d + 1, DayMath.epochDayOfMillis(end + 1));
    }

    @Test void epochDayOfMillisAgreesWithEpochDay() {
        Instant i = Instant.parse("2026-06-15T03:00:00Z"); // 23:00 EDT Jun 14
        assertEquals(DayMath.epochDay(i, DETROIT, RESET), DayMath.epochDayOfMillis(i.toEpochMilli()));
        assertEquals(LocalDate.of(2026, 6, 14).toEpochDay(), DayMath.epochDayOfMillis(i.toEpochMilli()));
    }
}
