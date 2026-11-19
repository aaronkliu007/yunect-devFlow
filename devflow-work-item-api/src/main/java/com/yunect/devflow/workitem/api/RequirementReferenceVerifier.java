package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;

public interface RequirementReferenceVerifier {
    void verify(TrustedRequestContext actor, ProjectRef project, UUID requirementId, long version);
}
