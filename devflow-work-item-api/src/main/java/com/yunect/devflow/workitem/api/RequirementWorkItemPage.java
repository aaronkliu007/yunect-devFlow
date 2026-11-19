package com.yunect.devflow.workitem.api;

import java.util.List;
import java.util.UUID;

public record RequirementWorkItemPage(List<Entry> items, UUID nextCursor) {
    public RequirementWorkItemPage { items = List.copyOf(items); }
    public record Entry(WorkItemView item, long requirementVersion) {}
}
