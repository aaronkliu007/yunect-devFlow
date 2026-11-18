package com.yunect.devflow.tenant.internal;

import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcTenantAdministrator implements TenantAdministrationPort {
    private final JdbcTemplate jdbc;
    private final TenantRegistryPort registry;
    private final TenantMembershipPort memberships;
    private final TenantBoundaryGuard guard;
    public JdbcTenantAdministrator(DataSource source, TenantRegistryPort registry, TenantMembershipPort memberships, TenantBoundaryGuard guard) {
        this.jdbc = new JdbcTemplate(Objects.requireNonNull(source));
        this.registry = Objects.requireNonNull(registry); this.memberships = Objects.requireNonNull(memberships); this.guard = Objects.requireNonNull(guard);
    }
    @Override public void requireAdministrator(TrustedRequestContext context, TenantId tenant) {
        guard.requireTenant(context, tenant);
        var record = registry.findById(tenant).orElseThrow(() -> new TenantAccessDeniedException("tenant unavailable"));
        if (!tenant.equals(record.id()) || record.status() != TenantStatus.ACTIVE || !memberships.isAllowed(context.subject(), tenant))
            throw new TenantAccessDeniedException("tenant administrator unavailable");
        var count = jdbc.queryForObject("SELECT COUNT(*) FROM tenant_administrators WHERE BINARY tenant_id=BINARY ? AND BINARY issuer=BINARY ? AND BINARY subject_id=BINARY ? AND enabled=TRUE",
                Integer.class, tenant.value(), context.subject().issuer(), context.subject().subject());
        if (count == null || count != 1) throw new TenantAccessDeniedException("tenant administrator required");
    }
}
