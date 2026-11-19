package com.yunect.devflow.requirement.api;
import java.util.List;
import java.util.UUID;
public record RequirementTargetItemsPage(List<Item> items, UUID nextCursor) {
 public RequirementTargetItemsPage { items=List.copyOf(items); }
 public record Item(UUID id,long version,String title) {}
}
