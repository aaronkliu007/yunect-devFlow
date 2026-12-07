package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.requirement.internal.RequirementLifecycleService;
import com.yunect.devflow.security.api.*;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Request-bound lifecycle operations with project and requirement resources isolated. */
final class TenantScopedRequirementLifecycle implements RequirementLifecyclePort {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;
    private final RequirementReadPort requirements;

    TenantScopedRequirementLifecycle(TenantModuleDataSources sources, ProjectAccessPort access, RequirementReadPort requirements) {
        this.sources = Objects.requireNonNull(sources);
        this.access = Objects.requireNonNull(access);
        this.requirements = Objects.requireNonNull(requirements);
    }
    private RequirementLifecycleService delegate(TrustedRequestContext actor, ProjectRef project) {
        Objects.requireNonNull(project, "project is required");
        var requirementSource = sources.require(actor, project.tenantId(), "requirement");
        return new RequirementLifecycleService(requirementSource, access, requirements);
    }
    @Override public RequirementLifecycle get(TrustedRequestContext c, ProjectRef p, UUID id) { return delegate(c,p).get(c,p,id); }
    @Override public RequirementLifecycle change(TrustedRequestContext c, ProjectRef p, UUID id, long version, long revision, UUID request, String target, String note) { return delegate(c,p).change(c,p,id,version,revision,request,target,note); }
    @Override public RequirementLifecycleHistoryPage history(TrustedRequestContext c, ProjectRef p, UUID id, Long before, int limit) { return delegate(c,p).history(c,p,id,before,limit); }
    @Override public List<RequirementStatusActivity> recentStatusChanges(TrustedRequestContext c, ProjectRef p, int limit) { return delegate(c,p).recentStatusChanges(c,p,limit); }
    @Override public Map<UUID,RequirementLifecycleSummary> batch(TrustedRequestContext c, ProjectRef p, List<UUID> ids) { return delegate(c,p).batch(c,p,ids); }
    @Override public Map<String,Long> statusCounts(TrustedRequestContext c, ProjectRef p) { return delegate(c,p).statusCounts(c,p); }
    @Override public RequirementPage search(TrustedRequestContext c, ProjectRef p, String status, UUID after, int limit, String keyword) { return delegate(c,p).search(c,p,status,after,limit,keyword); }
    @Override public RequirementPage search(TrustedRequestContext c, ProjectRef p, String status, UUID after, int limit, String keyword, UUID iteration) { return delegate(c,p).search(c,p,status,after,limit,keyword,iteration); }
}
