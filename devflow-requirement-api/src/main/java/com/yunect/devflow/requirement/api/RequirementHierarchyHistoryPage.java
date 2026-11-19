package com.yunect.devflow.requirement.api;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
public record RequirementHierarchyHistoryPage(List<Event> items, Long nextCursor) {
 public record Event(UUID requestId,long revision,UUID oldParentId,String oldParentTitle,UUID parentId,String parentTitle,String actorIssuer,String actorSubject,LocalDateTime createdAt) {}
}
