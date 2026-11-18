package com.yunect.devflow.project.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import java.util.Arrays;
import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcProjectGuestEligibility implements ProjectGuestAccessPort {
    private final JdbcTemplate jdbc;
    private final TenantRegistryPort registry;
    private final TenantMembershipPort memberships;
    public JdbcProjectGuestEligibility(DataSource source, TenantRegistryPort registry, TenantMembershipPort memberships) {
        this.jdbc = new JdbcTemplate(Objects.requireNonNull(source));
        this.registry = Objects.requireNonNull(registry); this.memberships = Objects.requireNonNull(memberships);
    }
    @Override public boolean allows(SubjectRef subject, ProjectRef project, ProjectAction action) {
        if (subject == null || !subject.active() || project == null || action == null || !activeTenant(project.tenantId())) return false;
        record Candidate(TenantId home, String permissions) {}
        var candidates = jdbc.query("SELECT home_tenant,permissions FROM project_invitations WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY target_issuer=BINARY ? AND BINARY target_subject=BINARY ? AND status='ACCEPTED' AND expires_at>UTC_TIMESTAMP(6)",
                (rs, n) -> new Candidate(new TenantId(rs.getString(1)), rs.getString(2)), project.tenantId().value(), project.localId(), subject.issuer(), subject.subject());
        return candidates.stream().anyMatch(value -> Arrays.asList(value.permissions().split(",")).contains(action.name())
                && activeTenant(value.home()) && memberships.isAllowed(subject, value.home()));
    }
    private boolean activeTenant(TenantId tenant) {
        return registry.findById(tenant).filter(record -> record.id().equals(tenant) && record.status() == TenantStatus.ACTIVE).isPresent();
    }
}
