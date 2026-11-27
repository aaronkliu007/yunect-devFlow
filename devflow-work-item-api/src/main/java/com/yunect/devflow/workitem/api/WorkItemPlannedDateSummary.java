package com.yunect.devflow.workitem.api;

import java.time.LocalDate;
import java.util.List;

public record WorkItemPlannedDateSummary(LocalDate asOf, List<Group> items) {
    public WorkItemPlannedDateSummary { items = List.copyOf(items); }
    public record Group(WorkItemType type, long overdue, long unscheduled, long unknownStatus) {}
}
