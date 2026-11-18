package com.yunect.devflow.tenant.internal;

import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.tenant.api.DuplicateTenantException;
import com.yunect.devflow.tenant.api.RegisterTenantCommand;
import com.yunect.devflow.tenant.api.TenantNotFoundException;
import com.yunect.devflow.tenant.api.TenantRecord;
import com.yunect.devflow.tenant.api.TenantRegistryAdminPort;
import com.yunect.devflow.tenant.api.TenantRegistryPort;
import com.yunect.devflow.tenant.api.TenantStatus;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

public final class JdbcTenantRegistryRepository implements TenantRegistryPort, TenantRegistryAdminPort {

    private static final RowMapper<TenantRecord> ROW_MAPPER = (resultSet, rowNumber) -> new TenantRecord(
            new TenantId(resultSet.getString("tenant_id")),
            resultSet.getString("display_name"),
            TenantStatus.valueOf(resultSet.getString("status")),
            resultSet.getTimestamp("created_at").toInstant(),
            resultSet.getTimestamp("updated_at").toInstant());

    private final JdbcTemplate jdbc;

    public JdbcTenantRegistryRepository(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(Objects.requireNonNull(dataSource, "dataSource must not be null"));
    }

    @Override
    public Optional<TenantRecord> findById(TenantId tenantId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        return jdbc.query(
                        """
                        SELECT tenant_id, display_name, status, created_at, updated_at
                        FROM tenant_registry
                        WHERE tenant_id = ?
                        """,
                        ROW_MAPPER,
                        tenantId.value())
                .stream()
                .findFirst();
    }

    @Override
    public TenantRecord register(RegisterTenantCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        var now = Instant.now();
        try {
            jdbc.update(
                    """
                    INSERT INTO tenant_registry
                        (tenant_id, display_name, status, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?)
                    """,
                    command.id().value(),
                    command.displayName(),
                    TenantStatus.ACTIVE.name(),
                    Timestamp.from(now),
                    Timestamp.from(now));
        } catch (DuplicateKeyException exception) {
            throw new DuplicateTenantException("tenant already exists: " + command.id(), exception);
        }
        return requireTenant(command.id());
    }

    @Override
    public TenantRecord updateStatus(TenantId tenantId, TenantStatus status) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(status, "status must not be null");
        var updated = jdbc.update(
                """
                UPDATE tenant_registry
                SET status = ?, updated_at = ?
                WHERE tenant_id = ?
                """,
                status.name(),
                Timestamp.from(Instant.now()),
                tenantId.value());
        if (updated == 0) {
            throw new TenantNotFoundException("tenant not found: " + tenantId);
        }
        return requireTenant(tenantId);
    }

    private TenantRecord requireTenant(TenantId tenantId) {
        return findById(tenantId)
                .orElseThrow(() -> new TenantNotFoundException("tenant not found: " + tenantId));
    }
}
