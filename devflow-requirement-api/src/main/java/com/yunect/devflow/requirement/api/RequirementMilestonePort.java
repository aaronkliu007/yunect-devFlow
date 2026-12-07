package com.yunect.devflow.requirement.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;
public interface RequirementMilestonePort {
 RequirementMilestone get(TrustedRequestContext actor,ProjectRef project,UUID requirement);
 RequirementMilestone change(TrustedRequestContext actor,ProjectRef project,UUID requirement,long expectedRequirement,long expectedLink,UUID request,UUID target,Long targetRevision);
 RequirementMilestoneHistoryPage history(TrustedRequestContext actor,ProjectRef project,UUID requirement,Long before,int limit);
 RequirementTargetItemsPage references(TrustedRequestContext actor,ProjectRef project,UUID target,UUID after,int limit);
}
