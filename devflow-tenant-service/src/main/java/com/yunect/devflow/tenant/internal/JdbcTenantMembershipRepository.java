package com.yunect.devflow.tenant.internal;

import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.tenant.api.TenantMembershipPort;
import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcTenantMembershipRepository implements TenantMembershipPort {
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
}
