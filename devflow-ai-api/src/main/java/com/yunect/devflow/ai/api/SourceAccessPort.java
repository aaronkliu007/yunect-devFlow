package com.yunect.devflow.ai.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;

/** Implementations must validate source identity, version, project and current user access. */
public interface SourceAccessPort {
    void requireAccess(TrustedRequestContext context, ProjectRef project, SourceReference source);
}
