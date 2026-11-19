package com.yunect.devflow.requirement.api;
import java.util.List;
public record RequirementTargetVersionHistoryPage(List<RequirementTargetVersionEvent> items,Long nextCursor) {public RequirementTargetVersionHistoryPage{items=List.copyOf(items);}}
