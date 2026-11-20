package com.yunect.devflow.workitem.api;

/** The assignee is currently unavailable; an earlier attempt may have committed. */
public final class WorkItemAssigneeUnavailableException extends IllegalStateException {
    public WorkItemAssigneeUnavailableException() { super("assignee unavailable; prior creation outcome must be checked"); }
}
