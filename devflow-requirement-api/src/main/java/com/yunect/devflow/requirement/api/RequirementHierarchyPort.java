package com.yunect.devflow.requirement.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;

/** Project-scoped requirement tree and child creation. */
public interface RequirementHierarchyPort {
    RequirementChildPage roots(TrustedRequestContext actor,ProjectRef project,UUID after,int limit);
    RequirementParent get(TrustedRequestContext actor,ProjectRef project,UUID id);
    RequirementVersion parentDetail(TrustedRequestContext actor,ProjectRef project,UUID id);
    RequirementVersion createChild(TrustedRequestContext actor,ProjectRef project,UUID parent,long expectedParent,UUID child,UUID request,String title,String description);
    RequirementParent change(TrustedRequestContext actor,ProjectRef project,UUID id,long expectedRequirement,long expectedLink,UUID request,UUID parent);
    RequirementChildPage children(TrustedRequestContext actor,ProjectRef project,UUID parent,UUID after,int limit);
    RequirementHierarchyHistoryPage history(TrustedRequestContext actor,ProjectRef project,UUID id,Long before,int limit);
}
