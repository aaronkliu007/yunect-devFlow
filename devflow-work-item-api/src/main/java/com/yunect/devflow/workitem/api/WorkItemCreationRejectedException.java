package com.yunect.devflow.workitem.api;

/** A creation was rejected before it could commit. */
public final class WorkItemCreationRejectedException extends IllegalArgumentException {
    public WorkItemCreationRejectedException() { super("work item creation rejected"); }
}
