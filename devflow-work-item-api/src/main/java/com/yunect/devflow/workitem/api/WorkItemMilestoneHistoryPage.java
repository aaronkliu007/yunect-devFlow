package com.yunect.devflow.workitem.api;
import java.util.List;
public record WorkItemMilestoneHistoryPage(List<WorkItemMilestoneEvent> items,Long nextCursor) {public WorkItemMilestoneHistoryPage{items=List.copyOf(items);}}
