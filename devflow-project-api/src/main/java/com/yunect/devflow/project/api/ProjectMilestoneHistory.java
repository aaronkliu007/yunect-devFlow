package com.yunect.devflow.project.api;
import java.util.List;
public record ProjectMilestoneHistory(List<ProjectMilestoneEvent> items,Long nextCursor) {public ProjectMilestoneHistory {items=List.copyOf(items);}}
