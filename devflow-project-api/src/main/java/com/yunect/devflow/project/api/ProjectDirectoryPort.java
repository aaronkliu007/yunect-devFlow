package com.yunect.devflow.project.api;

import com.yunect.devflow.security.api.*;
import java.util.List;
import java.util.Set;

public interface ProjectDirectoryPort {
    ProjectSummary create(TrustedRequestContext context, ProjectRef project, String name);
    List<ProjectSummary> list(TrustedRequestContext context, TenantId tenant);
    ProjectMemberChoices searchMembers(TrustedRequestContext context, ProjectRef project, String query);
    ProjectMemberPermissions memberPermissions(TrustedRequestContext context, ProjectRef project, SubjectRef target);
    ProjectMemberPermissions replacePermissions(TrustedRequestContext context, ProjectRef project, SubjectRef target, Set<ProjectAction> permissions, long expectedRevision);
    List<ProjectPermissionChange> history(TrustedRequestContext context, ProjectRef project);
}
