package com.yunect.devflow.weekly.internal;
/** The work item may exist, but the weekly action was not confirmed. Retry the same request. */
public final class WeeklyActionCreationPendingException extends RuntimeException {
 public WeeklyActionCreationPendingException(Throwable cause){super("weekly action creation requires reconciliation",cause);}
}
