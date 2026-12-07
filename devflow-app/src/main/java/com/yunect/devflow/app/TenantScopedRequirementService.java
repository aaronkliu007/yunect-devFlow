package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.requirement.internal.JdbcRequirementStore;
import com.yunect.devflow.requirement.internal.RequirementService;
import com.yunect.devflow.security.api.*;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Request-bound requirement management using separate project and requirement resources. */
final class TenantScopedRequirementService implements RequirementManagementPort {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;

    TenantScopedRequirementService(TenantModuleDataSources sources, ProjectAccessPort access) {
        this.sources = Objects.requireNonNull(sources);
        this.access = Objects.requireNonNull(access);
    }

    private RequirementService delegate(TrustedRequestContext actor, ProjectRef project) {
        Objects.requireNonNull(project, "project is required");
        var requirementSource = sources.require(actor, project.tenantId(), "requirement");
        return new RequirementService(access, new JdbcRequirementStore(requirementSource));
    }

    @Override public RequirementVersion getVersion(TrustedRequestContext c, ProjectRef p, UUID id, long version) { return delegate(c,p).getVersion(c,p,id,version); }
    @Override public RequirementVersion getCurrent(TrustedRequestContext c, ProjectRef p, UUID id) { return delegate(c,p).getCurrent(c,p,id); }
    @Override public RequirementPage searchPage(TrustedRequestContext c, ProjectRef p, String after, int limit, String keyword) { return delegate(c,p).searchPage(c,p,after,limit,keyword); }
    @Override public long publicNumber(TrustedRequestContext c, ProjectRef p, UUID id) { return delegate(c,p).publicNumber(c,p,id); }
    @Override public Map<UUID,Long> publicNumbers(TrustedRequestContext c, ProjectRef p, List<UUID> ids) { return delegate(c,p).publicNumbers(c,p,ids); }
    @Override public UUID findByPublicNumber(TrustedRequestContext c, ProjectRef p, long number) { return delegate(c,p).findByPublicNumber(c,p,number); }
    @Override public RequirementVersion create(TrustedRequestContext c, UUID id, ProjectRef p, String title, String description) { return delegate(c,p).create(c,id,p,title,description); }
    @Override public RequirementVersion revise(TrustedRequestContext c, UUID id, ProjectRef p, long version, String title, String description) { return delegate(c,p).revise(c,id,p,version,title,description); }
    @Override public RequirementVersion appendConclusion(TrustedRequestContext c, ProjectRef p, UUID id, long version, String body, String source, UUID requestId) { return delegate(c,p).appendConclusion(c,p,id,version,body,source,requestId); }
    @Override public RequirementConclusionPage conclusions(TrustedRequestContext c, ProjectRef p, UUID id, Long before, int limit) { return delegate(c,p).conclusions(c,p,id,before,limit); }
    @Override public List<RequirementVersion> list(TrustedRequestContext c, ProjectRef p) { return delegate(c,p).list(c,p); }
    @Override public List<RequirementVersion> history(TrustedRequestContext c, ProjectRef p, UUID id) { return delegate(c,p).history(c,p,id); }
    @Override public RequirementHistoryPage historyPage(TrustedRequestContext c, ProjectRef p, UUID id, Long before, int limit) { return delegate(c,p).historyPage(c,p,id,before,limit); }
}
