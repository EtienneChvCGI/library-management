package com.example.library;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * A clock for tests that always answers with a {@link Clock#fixed} clock, which the test
 * can replace to make time pass in the middle of a scenario.
 *
 * <p>{@link #setToday} and {@link #advanceDays} always place the clock at midnight UTC;
 * {@link #setNow} and {@link #advanceHours} keep the time of day.
 */
final class MutableClock extends Clock {

    private Clock fixed;

    MutableClock(LocalDate today) {
        setToday(today);
    }

    void setToday(LocalDate today) {
        fixed = Clock.fixed(today.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC);
    }

    void advanceDays(long days) {
        setToday(LocalDate.now(fixed).plusDays(days));
    }

    void setNow(LocalDateTime now) {
        fixed = Clock.fixed(now.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
    }

    void advanceHours(long hours) {
        setNow(LocalDateTime.now(fixed).plusHours(hours));
    }

    @Override
    public ZoneId getZone() {
        return fixed.getZone();
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return fixed.withZone(zone);
    }

    @Override
    public Instant instant() {
        return fixed.instant();
    }
}
