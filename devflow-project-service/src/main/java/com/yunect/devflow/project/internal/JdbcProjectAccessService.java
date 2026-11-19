package com.yunect.devflow.project.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcProjectAccessService implements ProjectAccessPort, ProjectSubjectEligibilityPort {
    private final JdbcTemplate jdbc;
    private final TenantBoundaryGuard tenantGuard;
    private final TenantRegistryPort tenants;
    private final TenantMembershipPort memberships;
    private final ProjectGuestAccessPort guests;
    public JdbcProjectAccessService(DataSource dataSource, TenantBoundaryGuard tenantGuard, TenantRegistryPort tenants, TenantMembershipPort memberships) {
        this(dataSource, tenantGuard, tenants, memberships, (subject, project, action) -> false);
    }
    public JdbcProjectAccessService(DataSource dataSource, TenantBoundaryGuard tenantGuard, TenantRegistryPort tenants, TenantMembershipPort memberships, ProjectGuestAccessPort guests) {
        jdbc = new JdbcTemplate(Objects.requireNonNull(dataSource));
        this.tenantGuard = Objects.requireNonNull(tenantGuard);
        this.tenants = Objects.requireNonNull(tenants);
        this.memberships = Objects.requireNonNull(memberships);
        this.guests = Objects.requireNonNull(guests);
    }
    @Override
    public void requireAccess(TrustedRequestContext context, ProjectRef project, ProjectAction action) {
        Objects.requireNonNull(project); Objects.requireNonNull(action);
        tenantGuard.requireTenant(context, project.tenantId());
        if (!allows(context.subject(), project, action)) throw new ProjectAccessDeniedException("project access denied");
    }
    @Override public boolean canView(SubjectRef subject, ProjectRef project) {
        return subject != null && subject.active() && project != null && allows(subject, project, ProjectAction.VIEW);
    }
    @Override public boolean canPerform(SubjectRef subject, ProjectRef project, ProjectAction action) {
        return subject != null && subject.active() && project != null && action != null && allows(subject, project, ProjectAction.VIEW) && allows(subject, project, action);
    }
    private boolean allows(SubjectRef subject, ProjectRef project, ProjectAction action) {
        var tenant = tenants.findById(project.tenantId()).orElseThrow(() -> new ProjectAccessDeniedException("tenant unavailable"));
        if (!tenant.id().equals(project.tenantId()) || tenant.status() != TenantStatus.ACTIVE)
            return false;
        if (memberships.isAllowed(subject, project.tenantId())) {
            var count = jdbc.queryForObject("SELECT COUNT(*) FROM project_grants WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY issuer=BINARY ? AND BINARY subject_id=BINARY ? AND BINARY action=BINARY ?", Integer.class,
                    project.tenantId().value(), project.localId(), subject.issuer(), subject.subject(), action.name());
            if (count != null && count == 1) return true;
        }
        return guests.allows(subject, project, action);
    }
}
