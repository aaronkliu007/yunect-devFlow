package com.yunect.devflow.workitem.api;
import java.util.List;
import java.util.UUID;
public record WorkItemPage(List<WorkItemView> items, UUID nextCursor) {
    public WorkItemPage { items = List.copyOf(items); }
}
