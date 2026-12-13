package com.yunect.devflow.project.api;

import com.yunect.devflow.security.api.*;
import java.util.List;
import java.util.Set;

public interface ProjectDirectoryPort {
    ProjectSummary create(TrustedRequestContext context, ProjectRef project, String name);
    ProjectSummary get(TrustedRequestContext context, ProjectRef project);
    /** Verify that every project exists and is currently visible; never returns partial results. */
    default void requireVisibleAll(TrustedRequestContext context, List<ProjectRef> projects) {
        for (var project : projects) get(context, project);
    }
    List<ProjectSummary> list(TrustedRequestContext context, TenantId tenant);
    ProjectPage listPage(TrustedRequestContext context, TenantId tenant, String after, int limit);
    ProjectMemberChoices searchMembers(TrustedRequestContext context, ProjectRef project, String query);
    ProjectGrantedMemberPage grantedMembers(TrustedRequestContext context, ProjectRef project, ProjectMemberCursor after, int limit);
    ProjectVisibleSubjectPage visibleSubjects(TrustedRequestContext context,ProjectRef project,String issuer,String after,int limit);
    default ProjectMemberChoices searchMembersForVerification(TrustedRequestContext context, ProjectRef project, String query) { return new ProjectMemberChoices(List.of(), true); }
    default ProjectMemberChoices searchMembersForRequirementAcceptance(TrustedRequestContext context, ProjectRef project, String query) { return new ProjectMemberChoices(List.of(), true); }
    default ProjectMemberChoices searchMembersForWorkItemReturn(TrustedRequestContext context, ProjectRef project, String query) { return new ProjectMemberChoices(List.of(), true); }
    default ProjectMemberChoices searchMembersForTesting(TrustedRequestContext context, ProjectRef project, String query) { return new ProjectMemberChoices(List.of(), true); }
    ProjectMemberPermissions memberPermissions(TrustedRequestContext context, ProjectRef project, SubjectRef target);
    ProjectMemberPermissions replacePermissions(TrustedRequestContext context, ProjectRef project, SubjectRef target, Set<ProjectAction> permissions, long expectedRevision);
    List<ProjectPermissionChange> history(TrustedRequestContext context, ProjectRef project);
}
