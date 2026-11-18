package com.yunect.devflow.tenant.internal;

import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class JdbcTenantAdministratorTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("tenant_admin_test").withUsername("tenant_admin_test").withPassword("test_password");
    @Test void onlyActiveExactAdministratorMayManageTheTenant() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        TenantSchemaMigrator.migrate(ds);
        var tenant = new TenantId("tenant-a");
        var registry = new JdbcTenantRegistryRepository(ds);
        registry.register(new RegisterTenantCommand(tenant, "研发中心"));
        var jdbc = new JdbcTemplate(ds);
        jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)", tenant.value(), "issuer", "alice", "ACTIVE");
        var admin = new JdbcTenantAdministrator(ds, registry, new JdbcTenantMembershipRepository(ds), new TenantBoundaryGuard());
        var ctx = new TrustedRequestContext(new SubjectRef("issuer", "alice", true), tenant, "r");
        assertThrows(TenantAccessDeniedException.class, () -> admin.requireAdministrator(ctx, tenant));
        jdbc.update("INSERT INTO tenant_administrators VALUES (?,?,?,?)", tenant.value(), "issuer", "alice", true);
        assertDoesNotThrow(() -> admin.requireAdministrator(ctx, tenant));
        var altered = new TrustedRequestContext(new SubjectRef("issuer", "alice ", true), tenant, "r2");
        assertThrows(TenantAccessDeniedException.class, () -> admin.requireAdministrator(altered, tenant));
        jdbc.update("UPDATE tenant_memberships SET status='SUSPENDED' WHERE tenant_id=?", tenant.value());
        assertThrows(TenantAccessDeniedException.class, () -> admin.requireAdministrator(ctx, tenant));
    }
}
