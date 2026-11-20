package com.yunect.devflow.workitem.api;
import java.util.List;
public record WorkItemIterationHistoryPage(List<WorkItemIterationEvent> items,Long nextCursor) {public WorkItemIterationHistoryPage{items=List.copyOf(items);}}
