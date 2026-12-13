package com.yunect.devflow.project.api;

import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;

public interface ProjectAccessPort {

    void requireAccess(TrustedRequestContext context, ProjectRef project, ProjectAction action);

    /** Requires the requested permission on every project; never returns partial authorization. */
    default void requireAccessAll(TrustedRequestContext context, List<ProjectRef> projects, ProjectAction action) {
        for (var project : projects) requireAccess(context, project, action);
    }
}

