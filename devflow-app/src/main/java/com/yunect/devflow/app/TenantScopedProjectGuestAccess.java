package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.JdbcProjectGuestEligibility;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.tenant.api.TenantMembershipPort;
import com.yunect.devflow.tenant.api.TenantRegistryPort;
import java.util.Objects;

/** Checks a project invitation before a project-scoped trusted context exists. */
final class TenantScopedProjectGuestAccess implements ProjectGuestAccessPort {
    private final TenantModuleDataSources sources;
    private final TenantRegistryPort tenants;
    private final TenantMembershipPort memberships;

    TenantScopedProjectGuestAccess(TenantModuleDataSources sources, TenantRegistryPort tenants, TenantMembershipPort memberships) {
        this.sources = Objects.requireNonNull(sources);
        this.tenants = Objects.requireNonNull(tenants);
        this.memberships = Objects.requireNonNull(memberships);
    }

    @Override public boolean allows(SubjectRef subject, ProjectRef project, ProjectAction action) {
        return sources.allowsProjectGuest(subject, project, action, ds -> new JdbcProjectGuestEligibility(ds, tenants, memberships));
    }
}
