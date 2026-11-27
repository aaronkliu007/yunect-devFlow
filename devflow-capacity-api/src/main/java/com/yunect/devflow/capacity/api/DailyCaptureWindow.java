package com.yunect.devflow.capacity.api;
import java.time.*;
import java.util.Objects;
/** The next-day window for creating a new daily factual snapshot. */
public record DailyCaptureWindow(ZoneId zone,LocalTime captureTime,Duration duration){
 public DailyCaptureWindow{Objects.requireNonNull(zone);Objects.requireNonNull(captureTime);Objects.requireNonNull(duration);if(duration.isNegative()||duration.isZero()||duration.compareTo(Duration.ofDays(1))>0)throw new IllegalArgumentException("invalid capture window");}
 public boolean permits(LocalDate date,Instant capturedAt){Objects.requireNonNull(date);Objects.requireNonNull(capturedAt);var opens=date.plusDays(1).atTime(captureTime).atZone(zone).toInstant();return !capturedAt.isBefore(opens)&&capturedAt.isBefore(opens.plus(duration));}
}
