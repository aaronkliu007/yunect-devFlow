package com.yunect.devflow.time.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.Map;

/** Approval and review queue for a specific version of an owner's time entry. */
public interface TimeApprovalPort {
    record State(String status,long revision,long entryVersion) { }
    record OwnState(String status,long revision,long entryVersion,String returnReason) { }
    record Event(UUID requestId,long revision,long entryVersion,String action,String previous,String current,String reason,String issuer,String subject,Instant at) { }
    record PendingEntry(TimeEntryView entry,String actorIssuer,String actorSubject,long approvalRevision) { }
    record PendingPage(List<PendingEntry> items,String nextCursor) { public PendingPage {items=List.copyOf(items);} }
    State get(TrustedRequestContext actor,ProjectRef project,UUID id,String issuer,String subject);
    Map<UUID,OwnState> ownStates(TrustedRequestContext actor,ProjectRef project,List<UUID> ids);
    State transition(TrustedRequestContext actor,ProjectRef project,UUID id,String issuer,String subject,long entryVersion,long expected,UUID request,String action,String reason);
    List<Event> history(TrustedRequestContext actor,ProjectRef project,UUID id,String issuer,String subject,int limit);
    List<Event> history(TrustedRequestContext actor,ProjectRef project,UUID id,String issuer,String subject,int limit,Long before);
    PendingPage pending(TrustedRequestContext actor,ProjectRef project,String after,int limit);
}
