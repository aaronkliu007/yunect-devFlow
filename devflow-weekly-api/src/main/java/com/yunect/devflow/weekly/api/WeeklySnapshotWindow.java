package com.yunect.devflow.weekly.api;

import java.time.*;
import java.util.Objects;

/** Configured first capture time and its exclusive closing boundary in the business time zone. */
public record WeeklySnapshotWindow(ZoneId zone, LocalTime captureTime, Duration duration) {
    public WeeklySnapshotWindow {
        Objects.requireNonNull(zone, "zone");
        Objects.requireNonNull(captureTime, "captureTime");
        Objects.requireNonNull(duration, "duration");
        if (duration.isZero() || duration.isNegative() || duration.compareTo(Duration.ofDays(7)) > 0)
            throw new IllegalArgumentException("invalid snapshot window");
    }
    public boolean permits(LocalDate weekStart, Instant capturedAt) {
        Objects.requireNonNull(weekStart, "weekStart");
        Objects.requireNonNull(capturedAt, "capturedAt");
        if (weekStart.getDayOfWeek() != DayOfWeek.MONDAY) throw new IllegalArgumentException("week must start on Monday");
        Instant opens = weekStart.plusWeeks(1).atTime(captureTime).atZone(zone).toInstant();
        return !capturedAt.isBefore(opens) && capturedAt.isBefore(opens.plus(duration));
    }
}
