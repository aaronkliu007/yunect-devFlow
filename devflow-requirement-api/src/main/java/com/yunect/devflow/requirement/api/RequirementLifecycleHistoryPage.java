package com.yunect.devflow.requirement.api;
import java.time.LocalDateTime;
import java.util.*;
public record RequirementLifecycleHistoryPage(List<Event> items,Long nextCursor) {
 public RequirementLifecycleHistoryPage {items=List.copyOf(items);}
 public record Event(UUID requestId,long revision,String fromStatus,String toStatus,long requirementVersion,String note,String issuer,String subject,LocalDateTime createdAt) {}
}
