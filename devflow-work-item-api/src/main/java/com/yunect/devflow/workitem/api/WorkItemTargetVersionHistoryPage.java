package com.yunect.devflow.workitem.api;
import java.util.List;
public record WorkItemTargetVersionHistoryPage(List<WorkItemTargetVersionEvent> items,Long nextCursor) {public WorkItemTargetVersionHistoryPage{items=List.copyOf(items);}}
