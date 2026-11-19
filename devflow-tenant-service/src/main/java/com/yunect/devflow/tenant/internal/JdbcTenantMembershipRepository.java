package com.yunect.devflow.tenant.internal;

import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.tenant.api.TenantMembershipPort;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.tenant.api.TenantChoice;
import com.yunect.devflow.tenant.api.TenantChoices;
import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcTenantMembershipRepository implements TenantMembershipPort, TenantMembershipDirectoryPort {
    private final JdbcTemplate jdbc;
    public JdbcTenantMembershipRepository(DataSource dataSource) {
        jdbc = new JdbcTemplate(Objects.requireNonNull(dataSource));
    }
    @Override
    public boolean isAllowed(SubjectRef subject, TenantId tenant) {
        Objects.requireNonNull(subject); Objects.requireNonNull(tenant);
        if (!subject.active()) return false;
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM tenant_memberships WHERE BINARY tenant_id=BINARY ? AND BINARY issuer=BINARY ? AND BINARY subject_id=BINARY ? AND status='ACTIVE'", Integer.class, tenant.value(), subject.issuer(), subject.subject());
        return count != null && count == 1;
    }
    @Override public TenantChoices choices(SubjectRef subject) {
        Objects.requireNonNull(subject);
        if (!subject.active()) return new TenantChoices(java.util.List.of(), false);
        var rows = jdbc.query("SELECT r.tenant_id,r.display_name FROM tenant_memberships m JOIN tenant_registry r ON BINARY r.tenant_id=BINARY m.tenant_id WHERE BINARY m.issuer=BINARY ? AND BINARY m.subject_id=BINARY ? AND m.status='ACTIVE' AND r.status='ACTIVE' ORDER BY BINARY r.tenant_id LIMIT 101",
            (rs,n) -> new TenantChoice(new TenantId(rs.getString(1)),rs.getString(2)), subject.issuer(), subject.subject());
        return new TenantChoices(rows.subList(0, Math.min(100, rows.size())), rows.size() > 100);
    }
}
