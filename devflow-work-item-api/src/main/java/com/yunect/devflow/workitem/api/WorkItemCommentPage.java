package com.yunect.devflow.workitem.api;

import java.util.List;
import java.util.UUID;

public record WorkItemCommentPage(List<WorkItemComment> items, UUID nextCursor) {
    public WorkItemCommentPage { items = List.copyOf(items); }
}
