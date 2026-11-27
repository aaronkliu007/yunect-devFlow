package com.yunect.devflow.workitem.api;

import java.util.Objects;
import java.util.Set;

/** UNKNOWN is a reporting category, not a workflow transition. */
public record WorkItemStatusSummaryEntry(WorkItemType type, String status, long count) {
    public WorkItemStatusSummaryEntry {
        Objects.requireNonNull(type);
        if (!Set.of("TODO", "IN_PROGRESS", "BLOCKED", "READY_FOR_TEST", "DONE", "UNKNOWN").contains(status) || count <= 0)
            throw new IllegalArgumentException("invalid status summary");
    }
}
