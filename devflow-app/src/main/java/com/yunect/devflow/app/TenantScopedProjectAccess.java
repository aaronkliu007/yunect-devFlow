package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.JdbcProjectAccessService;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import javax.sql.DataSource;
import java.util.Objects;
import java.util.List;
import java.util.function.Function;

/** Resolves the project store from the authenticated tenant for each access check. */
final class TenantScopedProjectAccess implements ProjectAccessPort {
    private final TenantModuleDataSources sources;
    private final TenantRegistryPort tenants;
    private final TenantMembershipPort memberships;
    private final Function<DataSource, ProjectGuestAccessPort> guests;

    TenantScopedProjectAccess(TenantModuleDataSources sources, TenantRegistryPort tenants,
                              TenantMembershipPort memberships, Function<DataSource, ProjectGuestAccessPort> guests) {
        this.sources = Objects.requireNonNull(sources);
        this.tenants = Objects.requireNonNull(tenants);
        this.memberships = Objects.requireNonNull(memberships);
        this.guests = Objects.requireNonNull(guests);
    }

    @Override public void requireAccess(TrustedRequestContext actor, ProjectRef project, ProjectAction action) {
        Objects.requireNonNull(project, "project is required");
        var source = sources.require(actor, project.tenantId(), "project");
        var access = new JdbcProjectAccessService(source, new TenantBoundaryGuard(), tenants, memberships,
                Objects.requireNonNull(guests.apply(source), "guest access is required"));
        access.requireAccess(actor, project, action);
    }
    @Override public void requireAccessAll(TrustedRequestContext actor, List<ProjectRef> projects, ProjectAction action) {
        Objects.requireNonNull(projects);
        if (projects.isEmpty()) return;
        var first=Objects.requireNonNull(projects.getFirst(), "project is required");
        if (projects.stream().anyMatch(p->p==null || !p.tenantId().equals(first.tenantId()))) {
            ProjectAccessPort.super.requireAccessAll(actor, projects, action); return;
        }
        var source=sources.require(actor,first.tenantId(),"project");
        new JdbcProjectAccessService(source,new TenantBoundaryGuard(),tenants,memberships,
                Objects.requireNonNull(guests.apply(source),"guest access is required")).requireAccessAll(actor,projects,action);
    }
}
