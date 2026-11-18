package com.yunect.devflow.workitem.internal;

public final class WorkItemConflictException extends RuntimeException {
    public WorkItemConflictException() { super("work item id conflicts with an existing request"); }
}
