package com.yunect.devflow.workitem.api;

/** Creation was rejected and no attempt with this request identity committed. */
public final class WorkItemCreationRejectedException extends IllegalArgumentException {
    public WorkItemCreationRejectedException() { super("work item creation rejected"); }
}
