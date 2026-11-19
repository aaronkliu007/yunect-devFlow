package com.yunect.devflow.workitem.api;

public enum WorkItemStatus {
    TODO, IN_PROGRESS, BLOCKED, DONE;
    public boolean canMoveTo(WorkItemStatus next) {
        return (this == TODO && (next == IN_PROGRESS || next == BLOCKED)) || (this == IN_PROGRESS && (next == DONE || next == BLOCKED)) || (this == BLOCKED && next == IN_PROGRESS) || (this == DONE && next == IN_PROGRESS);
    }
}
