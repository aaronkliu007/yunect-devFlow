package com.yunect.devflow.tenant.internal;

import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantId;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class JdbcTenantBootstrapTest {
    @Container static final MySQLContainer DB = new MySQLContainer("mysql:8.4.13").withDatabaseName("tenant_bootstrap");
    @Test void createsTenantMembershipAndAdministratorOnce() {
        var source = new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
        TenantSchemaMigrator.migrate(source);
        var init = new JdbcTenantBootstrap(source);
        var owner = new SubjectRef("https://devflow.local.invalid", "account-id", true);
        assertThrows(IllegalArgumentException.class, () -> init.createFirst(new TenantId("bad/path"), "Test", owner));
        init.createFirst(new TenantId("team"), "Team", owner);
        var jdbc = new JdbcTemplate(source);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM tenant_memberships WHERE tenant_id='team' AND subject_id='account-id' AND status='ACTIVE'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM tenant_administrators WHERE tenant_id='team' AND subject_id='account-id' AND enabled=TRUE", Integer.class));
        assertThrows(IllegalStateException.class, () -> init.createFirst(new TenantId("other"), "Other", owner));
    }
}
