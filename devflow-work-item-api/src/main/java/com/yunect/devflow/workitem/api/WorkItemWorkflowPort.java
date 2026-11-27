package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.Instant;
import java.util.*;

/** Project-scoped rules for existing status transitions. */
public interface WorkItemWorkflowPort {
 record Edge(WorkItemStatus from,WorkItemStatus to) { public Edge { Objects.requireNonNull(from);Objects.requireNonNull(to); } }
 record Snapshot(long revision,Set<Edge> edges) { public Snapshot { edges=Set.copyOf(edges); } }
 record Event(UUID requestId,long revision,Set<Edge> previous,Set<Edge> current,String actorIssuer,String actorSubject,Instant occurredAt) { public Event { previous=Set.copyOf(previous);current=Set.copyOf(current); } }
 record HistoryPage(List<Event> items,Long nextBefore) { public HistoryPage { items=List.copyOf(items); } }
 Snapshot get(TrustedRequestContext actor,ProjectRef project,WorkItemType type);
 long update(TrustedRequestContext actor,ProjectRef project,WorkItemType type,long expectedRevision,UUID requestId,Set<Edge> edges);
 List<Event> history(TrustedRequestContext actor,ProjectRef project,WorkItemType type,int limit);
 HistoryPage historyPage(TrustedRequestContext actor,ProjectRef project,WorkItemType type,Long before,int limit);
}
