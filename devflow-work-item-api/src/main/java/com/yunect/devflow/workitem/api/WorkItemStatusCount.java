package com.yunect.devflow.workitem.api;
import java.util.Objects;
public record WorkItemStatusCount(WorkItemType type, WorkItemStatus status, long count) {
    public WorkItemStatusCount { Objects.requireNonNull(type); Objects.requireNonNull(status); if(count<=0)throw new IllegalArgumentException("count must be positive"); }
}
