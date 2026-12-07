package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.JdbcProjectHierarchy;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.Objects;
import java.util.UUID;

/** Project hierarchy stays inside the caller's project resource. */
final class TenantScopedProjectHierarchy implements ProjectHierarchyPort {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;
    TenantScopedProjectHierarchy(TenantModuleDataSources sources, ProjectAccessPort access) {
        this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);
    }
    private ProjectHierarchyPort delegate(TrustedRequestContext actor, ProjectRef project) {
        Objects.requireNonNull(project,"project is required");
        return new JdbcProjectHierarchy(sources.require(actor,project.tenantId(),"project"),access);
    }
    @Override public Parent parent(TrustedRequestContext actor, ProjectRef child) { return delegate(actor,child).parent(actor,child); }
    @Override public ChildrenPage children(TrustedRequestContext actor, ProjectRef parent, String after, int limit) { return delegate(actor,parent).children(actor,parent,after,limit); }
    @Override public boolean within(TrustedRequestContext actor, ProjectRef root, ProjectRef candidate) { return delegate(actor,root).within(actor,root,candidate); }
    @Override public Parent setParent(TrustedRequestContext actor, ProjectRef child, ProjectRef parent, long revision, UUID request) { return delegate(actor,child).setParent(actor,child,parent,revision,request); }
}
