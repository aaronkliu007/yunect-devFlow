package com.yunect.devflow.workitem.api;

import java.util.List;
import java.util.UUID;
import java.time.LocalDate;

public record RequirementWorkItemPage(List<Entry> items, UUID nextCursor) {
    public RequirementWorkItemPage { items = List.copyOf(items); }
    public record Entry(WorkItemView item, long requirementVersion, LocalDate dueDate, String priority, String blockReason) {
        public Entry(WorkItemView item,long requirementVersion){this(item,requirementVersion,null,null,null);}
    }
}
