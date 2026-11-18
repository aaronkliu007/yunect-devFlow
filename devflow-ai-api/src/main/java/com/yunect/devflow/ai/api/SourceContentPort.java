package com.yunect.devflow.ai.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;

public interface SourceContentPort extends SourceAccessPort {
    SourceContent read(TrustedRequestContext context, ProjectRef project, SourceReference source);
    @Override
    default void requireAccess(TrustedRequestContext context, ProjectRef project, SourceReference source) {
        read(context, project, source);
    }
}
