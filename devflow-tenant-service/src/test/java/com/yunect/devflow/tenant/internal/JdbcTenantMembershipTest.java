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
class JdbcTenantMembershipTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("membership_test").withUsername("membership_test").withPassword("test_password");

    @Test void deniesAbsentSuspendedAndCaseMismatchedMemberships() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        TenantSchemaMigrator.migrate(ds);
        var tenant = new TenantId("team-a");
        new JdbcTenantRegistryRepository(ds).register(new RegisterTenantCommand(tenant, "部门"));
        var store = new JdbcTenantMembershipRepository(ds);
        var actor = new SubjectRef("https://issuer", "Alice", true);
        assertFalse(store.isAllowed(actor, tenant));
        var jdbc = new JdbcTemplate(ds);
        jdbc.update("INSERT INTO tenant_memberships (tenant_id, issuer, subject_id, status) VALUES (?,?,?,?)", tenant.value(), actor.issuer(), actor.subject(), "ACTIVE");
        assertTrue(store.isAllowed(actor, tenant));
        assertFalse(store.isAllowed(new SubjectRef(actor.issuer(), "alice", true), tenant));
        assertFalse(store.isAllowed(new SubjectRef(actor.issuer(), actor.subject(), false), tenant));
        jdbc.update("UPDATE tenant_memberships SET status='SUSPENDED' WHERE tenant_id=?", tenant.value());
        assertFalse(store.isAllowed(actor, tenant));
    }
}
