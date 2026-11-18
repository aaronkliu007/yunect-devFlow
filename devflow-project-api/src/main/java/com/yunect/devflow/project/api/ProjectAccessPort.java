package com.yunect.devflow.project.api;

import com.yunect.devflow.security.api.TrustedRequestContext;

public interface ProjectAccessPort {

    void requireAccess(TrustedRequestContext context, ProjectRef project, ProjectAction action);
}

