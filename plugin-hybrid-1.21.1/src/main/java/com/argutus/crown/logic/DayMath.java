package com.argutus.crown.logic;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * §C0 trace: the daily grain — every day-counted rule in the SPEC rolls on this boundary (§C0).
 * Audit sweep 1.2.1 (MED-14) \u2014 Crown's day boundary, aligned to the
 * daily scheduler: the Crown day rolls at the configured reset
 * (04:00) in America/Detroit, NOT at UTC midnight. Previously today()
 * was a UTC epoch-day while the daily trigger fired at 04:00 Detroit,
 * so charter expiry / term days rolled at 19:00\u201320:00 Detroit.
 * Pure and tested.
 */
public final class DayMath {

    public static final ZoneId ZONE = ZoneId.of("America/Detroit");
    public static final LocalTime RESET = LocalTime.of(4, 0);

    private DayMath() {}

    /** The reset-adjusted epoch day containing {@code instant} in {@code zone}. */
    public static long epochDay(Instant instant, ZoneId zone, LocalTime reset) {
        ZonedDateTime z = instant.atZone(zone);
        LocalDate d = z.toLocalDate();
        if (z.toLocalTime().isBefore(reset)) d = d.minusDays(1);
        return d.toEpochDay();
    }

    /** The reset-adjusted Detroit epoch day containing a millis timestamp. */
    public static long epochDayOfMillis(long epochMillis) {
        return epochDay(Instant.ofEpochMilli(epochMillis), ZONE, RESET);
    }

    /** The current Crown day (Detroit, 04:00 reset). */
    public static long today() { return epochDay(Instant.now(), ZONE, RESET); }

    /** Last millisecond of the given Crown (reset-adjusted Detroit) day. */
    public static long endOfDayMillis(long epochDay) {
        return ZonedDateTime.of(LocalDate.ofEpochDay(epochDay + 1), RESET, ZONE)
                .toInstant().toEpochMilli() - 1;
    }
}
