package com.yunect.devflow.requirement.api;
import java.time.LocalDateTime;
import java.util.*;
public record RequirementCriteriaHistoryPage(List<Event> items,Long nextCursor){
 public RequirementCriteriaHistoryPage{items=List.copyOf(items);}
 public record Event(UUID requestId,long version,String criteria,String issuer,String subject,LocalDateTime createdAt){}
}
