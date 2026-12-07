package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.requirement.internal.RequirementCriteriaService;
import com.yunect.devflow.security.api.*;
import java.util.Objects;
import java.util.UUID;

/** Routes acceptance criteria to the current tenant's requirement resource. */
final class TenantScopedRequirementCriteria implements RequirementCriteriaPort {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;
    private final RequirementReadPort requirements;

    TenantScopedRequirementCriteria(TenantModuleDataSources sources, ProjectAccessPort access, RequirementReadPort requirements) {
        this.sources = Objects.requireNonNull(sources);
        this.access = Objects.requireNonNull(access);
        this.requirements = Objects.requireNonNull(requirements);
    }

    private RequirementCriteriaService delegate(TrustedRequestContext actor, ProjectRef project) {
        Objects.requireNonNull(project, "project is required");
        var requirementSource = sources.require(actor, project.tenantId(), "requirement");
        return new RequirementCriteriaService(requirementSource, access, requirements);
    }
    @Override public RequirementCriteria get(TrustedRequestContext c, ProjectRef p, UUID id, long version) { return delegate(c,p).get(c,p,id,version); }
    @Override public RequirementCriteria change(TrustedRequestContext c, ProjectRef p, UUID id, long expected, UUID request, String criteria) { return delegate(c,p).change(c,p,id,expected,request,criteria); }
    @Override public RequirementCriteriaHistoryPage history(TrustedRequestContext c, ProjectRef p, UUID id, Long before, int limit) { return delegate(c,p).history(c,p,id,before,limit); }
}
