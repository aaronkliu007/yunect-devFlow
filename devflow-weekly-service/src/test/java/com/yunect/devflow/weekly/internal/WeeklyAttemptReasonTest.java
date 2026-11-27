package com.yunect.devflow.weekly.internal;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WeeklyAttemptReasonTest {
 @Test void reportsOnlyExplicitSafeReasons() {
  assertEquals("SNAPSHOT_MISSING", WeeklyAttemptReason.of(new WeeklyUnavailableException("SNAPSHOT_MISSING")));
  assertEquals("OWNER_UNAVAILABLE", WeeklyAttemptReason.of(new WeeklyUnavailableException("OWNER_UNAVAILABLE")));
  assertNull(WeeklyAttemptReason.of(new IllegalStateException("sensitive database error")));
 }
}
