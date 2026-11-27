package com.yunect.devflow.time.api;

public final class TimeActivityConflictException extends RuntimeException {
    public TimeActivityConflictException() { super("activity changed or already exists"); }
}
