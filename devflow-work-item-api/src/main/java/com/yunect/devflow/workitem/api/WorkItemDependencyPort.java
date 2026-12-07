package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface WorkItemDependencyPort extends WorkItemDependencyReadPort {
    record Event(UUID requestId, UUID itemId, String itemTitle, UUID prerequisiteId, String prerequisiteTitle,
                 boolean added, String actorSubject, LocalDateTime createdAt) {}
    record HistoryPage(List<Event> items, LocalDateTime nextAt, UUID nextRequest) {}
    boolean change(TrustedRequestContext actor, ProjectRef project, WorkItemId item, WorkItemId prerequisite, UUID request, boolean add);
    HistoryPage history(TrustedRequestContext actor, ProjectRef project, WorkItemId item, LocalDateTime beforeAt, UUID beforeRequest, int limit);
    WorkItemPage list(TrustedRequestContext actor, ProjectRef project, WorkItemId item, boolean prerequisites, UUID after, int limit);
}
