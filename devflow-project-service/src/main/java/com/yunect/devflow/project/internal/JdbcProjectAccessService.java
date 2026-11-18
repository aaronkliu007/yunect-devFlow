package com.yunect.devflow.project.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcProjectAccessService implements ProjectAccessPort {
    private final JdbcTemplate jdbc;
    private final TenantBoundaryGuard tenantGuard;
    private final TenantRegistryPort tenants;
    private final TenantMembershipPort memberships;
    public JdbcProjectAccessService(DataSource dataSource, TenantBoundaryGuard tenantGuard, TenantRegistryPort tenants, TenantMembershipPort memberships) {
        jdbc = new JdbcTemplate(Objects.requireNonNull(dataSource));
        this.tenantGuard = Objects.requireNonNull(tenantGuard);
        this.tenants = Objects.requireNonNull(tenants);
        this.memberships = Objects.requireNonNull(memberships);
    }
    @Override
    public void requireAccess(TrustedRequestContext context, ProjectRef project, ProjectAction action) {
        Objects.requireNonNull(project); Objects.requireNonNull(action);
        tenantGuard.requireTenant(context, project.tenantId());
        var tenant = tenants.findById(project.tenantId()).orElseThrow(() -> new ProjectAccessDeniedException("tenant unavailable"));
        if (!tenant.id().equals(project.tenantId()) || tenant.status() != TenantStatus.ACTIVE || !memberships.isAllowed(context.subject(), project.tenantId()))
            throw new ProjectAccessDeniedException("tenant membership unavailable");
        var count = jdbc.queryForObject("SELECT COUNT(*) FROM project_grants WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY issuer=BINARY ? AND BINARY subject_id=BINARY ? AND BINARY action=BINARY ?", Integer.class,
                project.tenantId().value(), project.localId(), context.subject().issuer(), context.subject().subject(), action.name());
        if (count == null || count != 1) throw new ProjectAccessDeniedException("project access denied");
    }
}
