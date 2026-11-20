package com.yunect.devflow.requirement.api;
import java.util.List;
public record RequirementIterationHistoryPage(List<RequirementIterationEvent> items,Long nextCursor) {public RequirementIterationHistoryPage{items=List.copyOf(items);}}
