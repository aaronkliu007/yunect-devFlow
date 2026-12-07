package com.yunect.devflow.requirement.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;

public interface RequirementTargetVersionPort {
    RequirementTargetVersion get(TrustedRequestContext actor,ProjectRef project,UUID requirement);
    RequirementTargetVersion change(TrustedRequestContext actor,ProjectRef project,UUID requirement,long expectedRequirement,long expectedLink,UUID request,UUID target,Long targetRevision);
    RequirementTargetVersionHistoryPage history(TrustedRequestContext actor,ProjectRef project,UUID requirement,Long before,int limit);
    RequirementTargetItemsPage references(TrustedRequestContext actor,ProjectRef project,UUID target,UUID after,int limit);
}
