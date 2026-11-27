package com.yunect.devflow.time.api;

/** The original or requested work date is in a locked project period. */
public final class TimePeriodLockedException extends RuntimeException {
    public TimePeriodLockedException() { super("project time period is locked"); }
}
