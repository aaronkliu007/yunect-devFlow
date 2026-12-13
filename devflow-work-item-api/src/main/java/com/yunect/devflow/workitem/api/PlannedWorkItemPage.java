package com.yunect.devflow.workitem.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record PlannedWorkItemPage(List<Entry> items, UUID nextCursor) {
    public PlannedWorkItemPage { items=List.copyOf(items); }
    public record Entry(WorkItemView item, WorkItemPriority priority, LocalDate startDate, LocalDate dueDate, WorkItemDetailsService.Severity severity) {
        public Entry(WorkItemView item, WorkItemPriority priority, LocalDate startDate, LocalDate dueDate) { this(item,priority,startDate,dueDate,null); }
    }
}
