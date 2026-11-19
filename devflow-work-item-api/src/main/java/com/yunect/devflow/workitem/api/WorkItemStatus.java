package com.yunect.devflow.workitem.api;

public enum WorkItemStatus {
    TODO, IN_PROGRESS, BLOCKED, READY_FOR_TEST, DONE;
    public boolean canMoveTo(WorkItemStatus next) {
        return (this == TODO && (next == IN_PROGRESS || next == BLOCKED)) || (this == IN_PROGRESS && (next == DONE || next == BLOCKED || next == READY_FOR_TEST)) || (this == BLOCKED && next == IN_PROGRESS) || (this == READY_FOR_TEST && next == IN_PROGRESS) || (this == DONE && next == IN_PROGRESS);
    }
}
