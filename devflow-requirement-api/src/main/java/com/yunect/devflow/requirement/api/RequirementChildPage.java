package com.yunect.devflow.requirement.api;
import java.util.List;
import java.util.UUID;
public record RequirementChildPage(List<Child> items, UUID nextCursor) {
 public record Child(UUID id,long version,String title) {}
}
