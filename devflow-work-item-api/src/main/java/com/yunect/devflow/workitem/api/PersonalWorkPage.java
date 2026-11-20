package com.yunect.devflow.workitem.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record PersonalWorkPage(List<Entry> items, UUID nextCursor) {
    public PersonalWorkPage { items = List.copyOf(items); }
    public record Entry(WorkItemView item, WorkItemPriority priority, LocalDate dueDate, String blockReason) {
        public Entry(WorkItemView item, WorkItemPriority priority, LocalDate dueDate) { this(item,priority,dueDate,null); }
    }
}
