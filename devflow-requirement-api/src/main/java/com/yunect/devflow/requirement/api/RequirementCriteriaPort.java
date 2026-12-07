package com.yunect.devflow.requirement.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;

public interface RequirementCriteriaPort {
    RequirementCriteria get(TrustedRequestContext actor, ProjectRef project, UUID id, long version);
    RequirementCriteria change(TrustedRequestContext actor, ProjectRef project, UUID id, long expectedVersion, UUID requestId, String criteria);
    RequirementCriteriaHistoryPage history(TrustedRequestContext actor, ProjectRef project, UUID id, Long before, int limit);
}
