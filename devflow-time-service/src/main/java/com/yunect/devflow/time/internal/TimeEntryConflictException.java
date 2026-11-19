package com.yunect.devflow.time.internal;
public final class TimeEntryConflictException extends RuntimeException {
    public TimeEntryConflictException() { super("time entry identifier already used for different data"); }
}
