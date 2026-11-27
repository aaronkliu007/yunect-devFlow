package com.yunect.devflow.requirement.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;

public interface RequirementChangeReadPort {
    RequirementChange get(TrustedRequestContext context, ProjectRef project, UUID changeId);
}
