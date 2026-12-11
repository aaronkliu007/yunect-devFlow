package com.yunect.devflow.tenant.internal;

import static org.junit.jupiter.api.Assertions.*;

import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantId;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

@Testcontainers
class JdbcAdditionalTenantProvisioningTest {
    @Container
    static final MySQLContainer DB = new MySQLContainer("mysql:8.4.13").withDatabaseName("tenant_additional");

    @Test
    void serializesResourceValidationWithTenantCreation() throws Exception {
        try (var connection = java.sql.DriverManager.getConnection(DB.getJdbcUrl(), "root", DB.getPassword()); var statement = connection.createStatement()) { statement.execute("CREATE DATABASE tenant_concurrent"); }
        var source = new DriverManagerDataSource(DB.getJdbcUrl().replace("/tenant_additional", "/tenant_concurrent"), "root", DB.getPassword());
        TenantSchemaMigrator.migrate(source);
        var service = new JdbcTenantBootstrap(source);
        var owner = new SubjectRef("local", "concurrent-owner", true);
        service.createFirst(new TenantId("concurrent-base"), "Base", owner);
        var entered = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var secondStarted = new java.util.concurrent.CountDownLatch(1);
        var secondValidated = new java.util.concurrent.CountDownLatch(1);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> service.createAdditional(new TenantId("concurrent-one"), "One", owner, () -> {
                entered.countDown();
                try { if (!release.await(20, java.util.concurrent.TimeUnit.SECONDS)) throw new IllegalStateException("timeout"); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException(e); }
            }));
            assertTrue(entered.await(20, java.util.concurrent.TimeUnit.SECONDS));
            var second = pool.submit(() -> { secondStarted.countDown(); service.createAdditional(new TenantId("concurrent-two"), "Two", owner, () -> {
                secondValidated.countDown();
                var count = new JdbcTemplate(source).queryForObject("SELECT COUNT(*) FROM tenant_registry WHERE tenant_id='concurrent-one'", Integer.class);
                if (count != 0) throw new IllegalStateException("configuration missing concurrent-one");
            }); });
            assertTrue(secondStarted.await(20, java.util.concurrent.TimeUnit.SECONDS));
            assertFalse(secondValidated.await(300, java.util.concurrent.TimeUnit.MILLISECONDS));
            release.countDown();
            first.get(30, java.util.concurrent.TimeUnit.SECONDS);
            var failure=assertThrows(java.util.concurrent.ExecutionException.class, () -> second.get(30, java.util.concurrent.TimeUnit.SECONDS));
            assertEquals("configuration missing concurrent-one", failure.getCause().getMessage());
            assertEquals(0, new JdbcTemplate(source).queryForObject("SELECT COUNT(*) FROM tenant_registry WHERE tenant_id='concurrent-two'", Integer.class));
        } finally { release.countDown(); pool.shutdownNow(); }
    }

    @Test
    void createsAnotherTenantAtomicallyAfterFirstBootstrap() {
        var source = new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
        TenantSchemaMigrator.migrate(source);
        var service = new JdbcTenantBootstrap(source);
        var owner = new SubjectRef("local", "owner-a", true);
        var ownerB = new SubjectRef("local", "owner-b", true);
        assertThrows(
                IllegalStateException.class, () -> service.createAdditional(new TenantId("team-b"), "Team B", ownerB));
        service.createFirst(new TenantId("team-a"), "Team A", owner);
        service.createAdditional(new TenantId("team-b"), "Team B", ownerB);
        var jdbc = new JdbcTemplate(source);
        assertEquals(
                1,
                jdbc.queryForObject(
                        "SELECT count(*) FROM tenant_memberships WHERE tenant_id='team-b' AND subject_id='owner-b' AND status='ACTIVE'",
                        Integer.class));
        assertEquals(
                1,
                jdbc.queryForObject(
                        "SELECT count(*) FROM tenant_administrators WHERE tenant_id='team-b' AND subject_id='owner-b' AND enabled=TRUE",
                        Integer.class));
        assertThrows(RuntimeException.class, () -> service.createAdditional(new TenantId("team-b"), "Other", owner));
        assertThrows(
                IllegalArgumentException.class,
                () -> service.createAdditional(new TenantId("bad/path"), "Invalid", owner));
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM tenant_registry", Integer.class));
        assertEquals(
                1,
                jdbc.queryForObject("SELECT count(*) FROM tenant_memberships WHERE tenant_id='team-b'", Integer.class));
    }
}
