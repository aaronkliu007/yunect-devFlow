package com.yunect.devflow.requirement.api;
import java.util.List;
import java.util.UUID;
public record PendingBaselineChangePage(List<Entry> items,UUID nextCursor){public PendingBaselineChangePage{items=List.copyOf(items);}public record Entry(RequirementChange change,RequirementItem requirement){} public record RequirementItem(UUID id,long version,String title){}}
