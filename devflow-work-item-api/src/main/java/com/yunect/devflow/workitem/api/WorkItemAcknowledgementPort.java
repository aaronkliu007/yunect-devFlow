package com.yunect.devflow.workitem.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;
import java.util.List;
import java.util.Map;
public interface WorkItemAcknowledgementPort {
 record HistoryEntry(long assignmentVersion,String actorIssuer,String actorSubject,java.time.Instant acknowledgedAt) {}
 record HistoryPage(List<HistoryEntry> items,Long nextBefore) { public HistoryPage { items=List.copyOf(items); } }
 HistoryPage history(TrustedRequestContext actor,ProjectRef project,WorkItemId item,Long before,int limit);
 /** Returns only items currently assigned to the authenticated subject; unknown history stays unknown. */
 Map<UUID, WorkItemAcknowledgement> currentForAssignee(TrustedRequestContext actor, ProjectRef project, List<UUID> itemIds);
 WorkItemAcknowledgement current(TrustedRequestContext actor,ProjectRef project,WorkItemId item);
 WorkItemAcknowledgement acknowledge(TrustedRequestContext actor,ProjectRef project,WorkItemId item,long assignmentVersion,UUID requestId);
}
