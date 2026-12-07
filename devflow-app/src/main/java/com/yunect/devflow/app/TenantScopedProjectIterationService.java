package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.JdbcProjectIteration;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Routes each iteration operation to the authenticated tenant's project resource. */
final class TenantScopedProjectIterationService implements ProjectIterationService {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;

    TenantScopedProjectIterationService(TenantModuleDataSources sources, ProjectAccessPort access) {
        this.sources = Objects.requireNonNull(sources);
        this.access = Objects.requireNonNull(access);
    }

    private ProjectIterationService delegate(TrustedRequestContext actor, ProjectRef project) {
        Objects.requireNonNull(project, "project is required");
        return new JdbcProjectIteration(sources.require(actor, project.tenantId(), "project"), access);
    }

    @Override public ProjectIteration create(TrustedRequestContext a, ProjectRef p, UUID id, String name, LocalDate start, LocalDate end) { return delegate(a,p).create(a,p,id,name,start,end); }
    @Override public ProjectIteration revise(TrustedRequestContext a, ProjectRef p, UUID id, long expected, UUID request, String name, LocalDate start, LocalDate end) { return delegate(a,p).revise(a,p,id,expected,request,name,start,end); }
    @Override public ProjectIteration transition(TrustedRequestContext a, ProjectRef p, UUID id, long expected, UUID request, String target) { return delegate(a,p).transition(a,p,id,expected,request,target); }
    @Override public ProjectIteration get(TrustedRequestContext a, ProjectRef p, UUID id) { return delegate(a,p).get(a,p,id); }
    @Override public Map<UUID,ProjectIteration> batch(TrustedRequestContext a, ProjectRef p, List<UUID> ids) { return delegate(a,p).batch(a,p,ids); }
    @Override public ProjectIterationPage list(TrustedRequestContext a, ProjectRef p, UUID after, int limit) { return delegate(a,p).list(a,p,after,limit); }
    @Override public ProjectIterationHistory history(TrustedRequestContext a, ProjectRef p, UUID id, Long before, int limit) { return delegate(a,p).history(a,p,id,before,limit); }
    @Override public <T> T withLockedIteration(TrustedRequestContext a, ProjectRef p, UUID id, java.util.function.Supplier<T> operation) { return delegate(a,p).withLockedIteration(a,p,id,operation); }
}
