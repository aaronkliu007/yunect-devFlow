package com.yunect.devflow.requirement.api;
import java.time.LocalDateTime;
import java.util.*;
public record RequirementAcceptanceOwnerHistoryPage(List<Event> items,Long nextCursor){
 public RequirementAcceptanceOwnerHistoryPage{items=List.copyOf(items);}
 public record Event(UUID requestId,long revision,String oldIssuer,String oldSubject,String issuer,String subject,String actorIssuer,String actorSubject,LocalDateTime createdAt){}
}
