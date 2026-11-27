package com.yunect.devflow.weekly.internal;

import java.util.Set;

final class WeeklyUnavailableException extends IllegalStateException {
 private static final Set<String> CODES = Set.of("SNAPSHOT_MISSING", "OWNER_UNAVAILABLE", "NOT_REQUIRED", "OUTSIDE_WINDOW");
 private final String code;
 WeeklyUnavailableException(String code) { super(code); if (!CODES.contains(code)) throw new IllegalArgumentException("unknown reason"); this.code=code; }
 String code() { return code; }
}
final class WeeklyAttemptReason {
 private WeeklyAttemptReason() {}
 static String of(IllegalStateException error) { return error instanceof WeeklyUnavailableException unavailable ? unavailable.code() : null; }
}
