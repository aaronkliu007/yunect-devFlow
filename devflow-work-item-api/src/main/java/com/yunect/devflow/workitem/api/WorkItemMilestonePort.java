package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;

public interface WorkItemMilestonePort {
    WorkItemMilestone get(TrustedRequestContext actor, ProjectRef project, WorkItemId item);
    WorkItemMilestone change(TrustedRequestContext actor, ProjectRef project, WorkItemId item, long expectedItem, long expectedLink, UUID request, UUID target, Long targetRevision);
    WorkItemMilestoneHistoryPage history(TrustedRequestContext actor, ProjectRef project, WorkItemId item, Long before, int limit);
    WorkItemTargetItemsPage references(TrustedRequestContext actor, ProjectRef project, UUID target, UUID after, int limit);
}
