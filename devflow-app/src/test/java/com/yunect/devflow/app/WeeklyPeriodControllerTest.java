package com.yunect.devflow.app;
import java.time.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class WeeklyPeriodControllerTest {
 @Test void determinesPreviousWeekUsingBusinessTimeZone(){
  var instant=Instant.parse("2026-11-22T16:30:00Z");
  assertEquals(LocalDate.of(2026,11,16),WeeklyPeriodController.previousWeek(ZoneId.of("Asia/Shanghai"),instant));
  assertEquals(LocalDate.of(2026,11,9),WeeklyPeriodController.previousWeek(ZoneId.of("America/Los_Angeles"),instant));
 }
}
