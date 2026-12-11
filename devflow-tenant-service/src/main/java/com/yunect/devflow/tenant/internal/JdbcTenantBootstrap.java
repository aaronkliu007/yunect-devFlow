package com.yunect.devflow.tenant.internal;

import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantId;
import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Offline first-tenant setup; caller must authenticate the initial owner. */
public final class JdbcTenantBootstrap {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    public JdbcTenantBootstrap(DataSource source) {
        jdbc = new JdbcTemplate(Objects.requireNonNull(source));
        transactions = new TransactionTemplate(new DataSourceTransactionManager(source));
    }

    public void createFirst(TenantId tenant, String name, SubjectRef owner) {
        createFirst(tenant, name, owner, () -> {});
    }

    public void createFirst(TenantId tenant, String name, SubjectRef owner, Runnable resourceCheck) {
        validate(tenant, name, owner);
        Objects.requireNonNull(resourceCheck);
        transactions.executeWithoutResult(status -> {
            Boolean completed = jdbc.queryForObject(
                    "SELECT completed FROM tenant_bootstrap_lock WHERE id=1 FOR UPDATE", Boolean.class);
            Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM tenant_registry", Integer.class);
            if (!Boolean.FALSE.equals(completed) || count == null || count != 0)
                throw new IllegalStateException("tenant registry already initialized");
            resourceCheck.run();
            insertTenant(tenant, name, owner);
            jdbc.update("UPDATE tenant_bootstrap_lock SET completed=TRUE WHERE id=1");
        });
    }
    /** Offline operator provisioning after initial setup; caller authenticates the owner. */
    public void createAdditional(TenantId tenant, String name, SubjectRef owner) {
        createAdditional(tenant, name, owner, () -> {});
    }

    public void createAdditional(TenantId tenant, String name, SubjectRef owner, Runnable resourceCheck) {
        validate(tenant, name, owner);
        Objects.requireNonNull(resourceCheck);
        transactions.executeWithoutResult(status -> {
            Boolean completed = jdbc.queryForObject(
                    "SELECT completed FROM tenant_bootstrap_lock WHERE id=1 FOR UPDATE", Boolean.class);
            if (!Boolean.TRUE.equals(completed)) throw new IllegalStateException("initial tenant setup required");
            resourceCheck.run();
            insertTenant(tenant, name, owner);
        });
    }

    private static void validate(TenantId tenant, String name, SubjectRef owner) {
        Objects.requireNonNull(tenant);
        Objects.requireNonNull(owner);
        if (!tenant.value().matches("[a-z0-9][a-z0-9_-]{0,63}")
                || name == null
                || name.isBlank()
                || name.strip().length() > 160
                || !owner.active()
                || owner.issuer().length() > 255
                || owner.subject().length() > 255) throw new IllegalArgumentException("invalid tenant");
    }

    private void insertTenant(TenantId tenant, String name, SubjectRef owner) {
        jdbc.update(
                "INSERT INTO tenant_registry (tenant_id,display_name,status,created_at,updated_at) VALUES (?,?,'ACTIVE',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",
                tenant.value(),
                name.strip());
        jdbc.update(
                "INSERT INTO tenant_memberships (tenant_id,issuer,subject_id,status) VALUES (?,?,?,'ACTIVE')",
                tenant.value(),
                owner.issuer(),
                owner.subject());
        jdbc.update(
                "INSERT INTO tenant_administrators (tenant_id,issuer,subject_id,enabled) VALUES (?,?,?,TRUE)",
                tenant.value(),
                owner.issuer(),
                owner.subject());
    }
}
