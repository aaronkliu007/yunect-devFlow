package com.yunect.devflow.requirement.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
import java.util.UUID;

/** Requirement operations exposed to application adapters without a storage dependency. */
public interface RequirementManagementPort extends RequirementReadPort {
    RequirementVersion create(TrustedRequestContext actor, UUID id, ProjectRef project, String title, String description);
    RequirementVersion revise(TrustedRequestContext actor, UUID id, ProjectRef project, long previousVersion, String title, String description);
    RequirementVersion appendConclusion(TrustedRequestContext actor, ProjectRef project, UUID id, long previousVersion, String body, String source, UUID requestId);
    RequirementConclusionPage conclusions(TrustedRequestContext actor, ProjectRef project, UUID id, Long before, int limit);
    List<RequirementVersion> list(TrustedRequestContext actor, ProjectRef project);
    List<RequirementVersion> history(TrustedRequestContext actor, ProjectRef project, UUID id);
    RequirementHistoryPage historyPage(TrustedRequestContext actor, ProjectRef project, UUID id, Long before, int limit);
}
