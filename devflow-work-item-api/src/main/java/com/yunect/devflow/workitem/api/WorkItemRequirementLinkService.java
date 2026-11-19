package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
import java.util.UUID;

public interface WorkItemRequirementLinkService {
    WorkItemView linkRequirement(TrustedRequestContext actor, ProjectRef project, WorkItemId id, long expectedVersion, UUID requirementId, long requirementVersion);
    WorkItemView unlinkRequirement(TrustedRequestContext actor, ProjectRef project, WorkItemId id, long expectedVersion);
    WorkItemRequirementLink requirementLink(TrustedRequestContext actor, ProjectRef project, WorkItemId id);
    List<WorkItemRequirementLinkEvent> requirementLinkHistory(TrustedRequestContext actor, ProjectRef project, WorkItemId id);
    RequirementWorkItemPage linkedWorkItems(TrustedRequestContext actor, ProjectRef project, UUID requirementId, UUID after, int limit);
}
