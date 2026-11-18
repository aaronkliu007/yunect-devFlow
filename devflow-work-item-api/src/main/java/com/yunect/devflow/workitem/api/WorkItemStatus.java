package com.yunect.devflow.workitem.api;

public enum WorkItemStatus {
    TODO, IN_PROGRESS, DONE;
    public boolean canMoveTo(WorkItemStatus next) {
        return (this == TODO && next == IN_PROGRESS) || (this == IN_PROGRESS && next == DONE) || (this == DONE && next == IN_PROGRESS);
    }
}
