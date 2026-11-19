package com.yunect.devflow.requirement.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;

public interface RequirementReadPort {
    RequirementVersion getVersion(TrustedRequestContext context, ProjectRef project, UUID id, long version);
    RequirementVersion getCurrent(TrustedRequestContext context, ProjectRef project, UUID id);
}
