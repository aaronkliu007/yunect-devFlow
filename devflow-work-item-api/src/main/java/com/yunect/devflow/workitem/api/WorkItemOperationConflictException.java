package com.yunect.devflow.workitem.api;

/** A request conflicts with an existing work item or its current revision. */
public class WorkItemOperationConflictException extends RuntimeException {
    public WorkItemOperationConflictException() { super("work item operation conflicts with current state"); }
}
