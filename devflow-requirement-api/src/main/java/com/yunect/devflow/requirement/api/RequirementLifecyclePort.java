package com.yunect.devflow.requirement.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface RequirementLifecyclePort extends RequirementStatusActivityQuery {
    RequirementLifecycle get(TrustedRequestContext actor, ProjectRef project, UUID id);
    RequirementLifecycle change(TrustedRequestContext actor, ProjectRef project, UUID id, long expectedVersion, long expectedRevision, UUID request, String target, String note);
    RequirementLifecycleHistoryPage history(TrustedRequestContext actor, ProjectRef project, UUID id, Long before, int limit);
    Map<UUID, RequirementLifecycleSummary> batch(TrustedRequestContext actor, ProjectRef project, List<UUID> ids);
    Map<String, Long> statusCounts(TrustedRequestContext actor, ProjectRef project);
    RequirementPage search(TrustedRequestContext actor, ProjectRef project, String status, UUID after, int limit, String keyword);
    RequirementPage search(TrustedRequestContext actor, ProjectRef project, String status, UUID after, int limit, String keyword, UUID iterationId);
}
