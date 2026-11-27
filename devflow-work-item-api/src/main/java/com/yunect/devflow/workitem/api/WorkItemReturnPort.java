package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A return is an explicit reassignment and does not change the work status. */
public interface WorkItemReturnPort {
 record Availability(long version, boolean canReturn, Event currentReturn) {}
 record Receipt(long version, Instant returnedAt) {}
 record Event(long version, String actorIssuer, String actorSubject, String recipientIssuer, String recipientSubject, String reason, Instant returnedAt, String expectation, LocalDate expectedResponseBy, String kind) {}
 record Page(List<Event> items, Long nextBefore) { public Page { items=List.copyOf(items); } }
 record HandoffSummary(String kind, LocalDate expectedResponseBy) {}
 Availability availability(TrustedRequestContext actor, ProjectRef project, WorkItemId item);
 default Receipt returnTo(TrustedRequestContext actor, ProjectRef project, WorkItemId item, long expectedVersion, SubjectRef recipient, String reason, UUID requestId) { return returnTo(actor,project,item,expectedVersion,recipient,reason,null,null,requestId); }
 Receipt returnTo(TrustedRequestContext actor, ProjectRef project, WorkItemId item, long expectedVersion, SubjectRef recipient, String reason, String expectation, LocalDate expectedResponseBy, UUID requestId);
 Receipt transferTo(TrustedRequestContext actor, ProjectRef project, WorkItemId item, long expectedVersion, SubjectRef recipient, String reason, String expectation, LocalDate expectedResponseBy, UUID requestId);
 Page history(TrustedRequestContext actor, ProjectRef project, WorkItemId item, Long before, int limit);
 Map<UUID, HandoffSummary> currentHandoffs(TrustedRequestContext actor, ProjectRef project, List<UUID> ids);
 default Map<UUID, LocalDate> currentHandoffDates(TrustedRequestContext actor, ProjectRef project, List<UUID> ids) { var dates=new java.util.HashMap<UUID,LocalDate>();currentHandoffs(actor,project,ids).forEach((id,handoff)->{if(handoff.expectedResponseBy()!=null)dates.put(id,handoff.expectedResponseBy());});return Map.copyOf(dates); }
}
