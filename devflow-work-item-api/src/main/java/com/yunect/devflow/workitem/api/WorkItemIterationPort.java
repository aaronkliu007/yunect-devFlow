package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;

public interface WorkItemIterationPort {
    WorkItemIteration get(TrustedRequestContext actor, ProjectRef project, WorkItemId item);
    WorkItemIteration change(TrustedRequestContext actor, ProjectRef project, WorkItemId item, long expectedItem, long expectedLink, UUID request, UUID target, Long targetRevision);
    WorkItemIterationHistoryPage history(TrustedRequestContext actor, ProjectRef project, WorkItemId item, Long before, int limit);
    WorkItemTargetItemsPage references(TrustedRequestContext actor, ProjectRef project, UUID target, UUID after, int limit);
    WorkItemIterationSummary summary(TrustedRequestContext actor, ProjectRef project, UUID target);
}
