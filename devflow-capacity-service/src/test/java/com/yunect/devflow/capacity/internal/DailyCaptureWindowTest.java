package com.yunect.devflow.capacity.internal;
import com.yunect.devflow.capacity.api.DailyCaptureWindow;
import java.time.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class DailyCaptureWindowTest {
 @Test void capturesOnlyWithinTheNextDayWindow(){var window=new DailyCaptureWindow(ZoneId.of("Asia/Shanghai"),LocalTime.of(2,0),Duration.ofHours(2));var date=LocalDate.of(2026,11,22);assertFalse(window.permits(date,Instant.parse("2026-11-22T17:59:59Z")));assertTrue(window.permits(date,Instant.parse("2026-11-22T18:00:00Z")));assertFalse(window.permits(date,Instant.parse("2026-11-22T20:00:00Z")));assertThrows(IllegalArgumentException.class,()->new DailyCaptureWindow(ZoneId.of("UTC"),LocalTime.NOON,Duration.ZERO));}
}
