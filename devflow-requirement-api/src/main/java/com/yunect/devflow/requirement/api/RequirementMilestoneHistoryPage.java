package com.yunect.devflow.requirement.api;
import java.util.List;
public record RequirementMilestoneHistoryPage(List<RequirementMilestoneEvent> items,Long nextCursor) {public RequirementMilestoneHistoryPage{items=List.copyOf(items);}}
