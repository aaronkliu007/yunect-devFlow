package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.requirement.internal.RequirementIterationService;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Routes requirement iteration links to tenant resources; serializes target changes while linking. */
final class TenantScopedRequirementIterationService implements RequirementIterationPort {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;
    private final RequirementReadPort requirements;
    private final ProjectIterationService iterations;

    TenantScopedRequirementIterationService(TenantModuleDataSources sources, ProjectAccessPort access,
            RequirementReadPort requirements, ProjectIterationService iterations) {
        this.sources = Objects.requireNonNull(sources);
        this.access = Objects.requireNonNull(access);
        this.requirements = Objects.requireNonNull(requirements);
        this.iterations = Objects.requireNonNull(iterations);
    }

    private RequirementIterationService delegate(TrustedRequestContext actor, ProjectRef project) {
        Objects.requireNonNull(project, "project is required");
        return new RequirementIterationService(sources.require(actor, project.tenantId(), "requirement"), access, requirements, iterations);
    }

    @Override public RequirementIteration get(TrustedRequestContext a, ProjectRef p, UUID requirement) { return delegate(a,p).get(a,p,requirement); }
    @Override public RequirementIteration change(TrustedRequestContext a, ProjectRef p, UUID requirement, long expectedRequirement, long expectedLink, UUID request, UUID target, Long targetRevision) {
        return delegate(a,p).change(a,p,requirement,expectedRequirement,expectedLink,request,target,targetRevision);
    }
    @Override public RequirementIterationHistoryPage history(TrustedRequestContext a, ProjectRef p, UUID requirement, Long before, int limit) { return delegate(a,p).history(a,p,requirement,before,limit); }
    @Override public RequirementTargetItemsPage references(TrustedRequestContext a, ProjectRef p, UUID target, UUID after, int limit) { return delegate(a,p).references(a,p,target,after,limit); }
    @Override public Map<String,Long> statusCounts(TrustedRequestContext a, ProjectRef p, UUID target) { return delegate(a,p).statusCounts(a,p,target); }
}
