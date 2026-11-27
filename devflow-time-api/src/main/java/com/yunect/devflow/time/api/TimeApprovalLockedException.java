package com.yunect.devflow.time.api;

/** Submitted or approved entries must be returned before their content can change. */
public final class TimeApprovalLockedException extends RuntimeException {
    public TimeApprovalLockedException(){super("submitted or approved time entry is not editable");}
}
