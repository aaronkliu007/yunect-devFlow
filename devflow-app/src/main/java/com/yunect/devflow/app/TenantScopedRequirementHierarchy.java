package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.requirement.internal.RequirementHierarchyService;
import java.util.Objects;

/** Routes the complete requirement tree to the trusted tenant's requirement store. */
final class TenantScopedRequirementHierarchy implements RequirementHierarchyPort {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;
    private final RequirementReadPort requirements;
    TenantScopedRequirementHierarchy(TenantModuleDataSources sources, ProjectAccessPort access, RequirementReadPort requirements) {
        this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);this.requirements=Objects.requireNonNull(requirements);
    }
    private RequirementHierarchyPort delegate(TrustedRequestContext actor, ProjectRef project) {
        Objects.requireNonNull(project, "project is required");
        return new RequirementHierarchyService(sources.require(actor,project.tenantId(),"requirement"),access,requirements);
    }
    @Override public RequirementChildPage roots(TrustedRequestContext actor,ProjectRef project,UUID after,int limit) { return delegate(actor,project).roots(actor, project, after, limit); }
    @Override public RequirementParent get(TrustedRequestContext actor,ProjectRef project,UUID id) { return delegate(actor,project).get(actor, project, id); }
    @Override public RequirementVersion parentDetail(TrustedRequestContext actor,ProjectRef project,UUID id) { return delegate(actor,project).parentDetail(actor, project, id); }
    @Override public RequirementVersion createChild(TrustedRequestContext actor,ProjectRef project,UUID parent,long expectedParent,UUID child,UUID request,String title,String description) { return delegate(actor,project).createChild(actor, project, parent, expectedParent, child, request, title, description); }
    @Override public RequirementParent change(TrustedRequestContext actor,ProjectRef project,UUID id,long expectedRequirement,long expectedLink,UUID request,UUID parent) { return delegate(actor,project).change(actor, project, id, expectedRequirement, expectedLink, request, parent); }
    @Override public RequirementChildPage children(TrustedRequestContext actor,ProjectRef project,UUID parent,UUID after,int limit) { return delegate(actor,project).children(actor, project, parent, after, limit); }
    @Override public RequirementHierarchyHistoryPage history(TrustedRequestContext actor,ProjectRef project,UUID id,Long before,int limit) { return delegate(actor,project).history(actor, project, id, before, limit); }
}
