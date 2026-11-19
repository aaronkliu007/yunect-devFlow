package com.yunect.devflow.workitem.api;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
public record WorkItemHierarchyHistoryPage(List<Event> items,Long nextCursor){
 public record Event(UUID requestId,long revision,UUID oldParentId,String oldParentTitle,UUID parentId,String parentTitle,String actorSubject,LocalDateTime createdAt){}
}
