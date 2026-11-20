package com.yunect.devflow.requirement.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;

public interface RequirementReadPort {
    RequirementVersion getVersion(TrustedRequestContext context, ProjectRef project, UUID id, long version);
    RequirementPage searchPage(TrustedRequestContext context, ProjectRef project, String after, int limit, String keyword);
    RequirementVersion getCurrent(TrustedRequestContext context, ProjectRef project, UUID id);
}
