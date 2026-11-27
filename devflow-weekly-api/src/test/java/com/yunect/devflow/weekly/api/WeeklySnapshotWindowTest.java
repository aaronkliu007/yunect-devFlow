package com.yunect.devflow.weekly.api;
import org.junit.jupiter.api.Test;
import java.time.*;
import static org.junit.jupiter.api.Assertions.*;
class WeeklySnapshotWindowTest {
 @Test void capturesOnlyAfterCutoffAndWithinConfiguredWindow(){
  var zone=ZoneId.of("Asia/Shanghai");var policy=new WeeklySnapshotWindow(zone,LocalTime.MIDNIGHT,Duration.ofHours(2));var week=LocalDate.of(2026,11,16);
  assertFalse(policy.permits(week,Instant.parse("2026-11-22T15:59:59Z")));
  assertTrue(policy.permits(week,Instant.parse("2026-11-22T16:00:00Z")));
  assertTrue(policy.permits(week,Instant.parse("2026-11-22T17:59:59Z")));
  assertFalse(policy.permits(week,Instant.parse("2026-11-22T18:00:00Z")));
  assertFalse(policy.permits(week.minusWeeks(1),Instant.parse("2026-11-22T16:00:00Z")));
  assertThrows(IllegalArgumentException.class,()->policy.permits(week.plusDays(1),Instant.now()));
 }
 @Test void rejectsUnboundedOrInvalidConfiguration(){assertThrows(IllegalArgumentException.class,()->new WeeklySnapshotWindow(ZoneId.of("UTC"),LocalTime.NOON,Duration.ZERO));assertThrows(IllegalArgumentException.class,()->new WeeklySnapshotWindow(ZoneId.of("UTC"),LocalTime.NOON,Duration.ofDays(8)));}
}
