package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.test.api.TestCaseSearchPort;
import com.yunect.devflow.test.internal.TestManagementService;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Prototype: callers must supply project authorization routed to the same tenant. */
final class TenantScopedTestCaseSearch implements TestCaseSearchPort {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;

    TenantScopedTestCaseSearch(TenantModuleDataSources sources, ProjectAccessPort access) {
        this.sources = Objects.requireNonNull(sources);
        this.access = Objects.requireNonNull(access);
    }

    private TestCaseSearchPort delegate(TrustedRequestContext actor, ProjectRef project) {
        Objects.requireNonNull(project, "project is required");
        return new TestManagementService(sources.require(actor, project.tenantId(), "test-management"), access,
                (a, p, id, version) -> { throw new UnsupportedOperationException("read-only adapter"); });
    }

    @Override public Hit findCurrent(TrustedRequestContext a, ProjectRef p, UUID id) { return delegate(a,p).findCurrent(a,p,id); }
    @Override public Page searchCases(TrustedRequestContext a, ProjectRef p, UUID after, int limit, String keyword) { return delegate(a,p).searchCases(a,p,after,limit,keyword); }
    @Override public long publicNumber(TrustedRequestContext a, ProjectRef p, UUID id) { return delegate(a,p).publicNumber(a,p,id); }
    @Override public Map<UUID,Long> publicNumbers(TrustedRequestContext a, ProjectRef p, List<UUID> ids) { return delegate(a,p).publicNumbers(a,p,ids); }
    @Override public UUID findByPublicNumber(TrustedRequestContext a, ProjectRef p, long number) { return delegate(a,p).findByPublicNumber(a,p,number); }
}
