package com.yunect.devflow.app;

import static org.junit.jupiter.api.Assertions.*;

import com.yunect.devflow.security.api.TenantId;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

@Testcontainers
class TenantSharedDatabaseIsolationTest {
    private static final String PASSWORD = "poc_test_password";

    @Container
    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13")
            .withDatabaseName("poccontrol")
            .withUsername("pocuser")
            .withPassword(PASSWORD);

    @Test
    void moduleReadinessRejectsMissingAndPendingMigrationsWithoutChangingSchema() throws Exception {
        try (var admin = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", PASSWORD); var sql = admin.createStatement()) {
            sql.execute("CREATE DATABASE readiness_test");
            sql.execute("CREATE USER 'readiness_runtime'@'%' IDENTIFIED BY '" + PASSWORD + "'");
        }
        var migration = source("readiness_test", "root");
        assertThrows(IllegalStateException.class, () -> TenantModuleSchemaReadiness.verify("project", migration));
        assertTrue(new org.springframework.jdbc.core.JdbcTemplate(migration).queryForList("SHOW TABLES", String.class).isEmpty());
        com.yunect.devflow.project.internal.ProjectSchemaMigrator.migrate(migration);
        try (var admin = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", PASSWORD); var sql = admin.createStatement()) {
            sql.execute("GRANT SELECT ON readiness_test.flyway_project_schema_history TO 'readiness_runtime'@'%'");
        }
        var runtime = source("readiness_test", "readiness_runtime");
        TenantModuleSchemaReadiness.verify("project", runtime);
        try (var c = runtime.getConnection(); var sql = c.createStatement()) {
            assertThrows(SQLException.class, () -> sql.execute("CREATE TABLE forbidden_readiness_ddl(id INT)"));
        }
        new org.springframework.jdbc.core.JdbcTemplate(migration).update("DELETE FROM flyway_project_schema_history WHERE version='9'");
        assertThrows(IllegalStateException.class, () -> TenantModuleSchemaReadiness.verify("project", runtime));
        assertFalse(new org.springframework.jdbc.core.JdbcTemplate(migration).queryForList("SHOW TABLES", String.class).contains("forbidden_readiness_ddl"));
        assertThrows(IllegalArgumentException.class, () -> TenantModuleSchemaReadiness.verify("unknown", runtime));
    }

    @Test
    void capacityControlAndTenantMigrationsKeepPersonalAndProjectTablesSeparate() throws Exception {
        try (var admin = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", PASSWORD); var sql = admin.createStatement()) {
            sql.execute("CREATE DATABASE capacity_control_split");
            sql.execute("CREATE DATABASE capacity_tenant_split");
            sql.execute("CREATE DATABASE capacity_legacy_split");
        }
        var control = source("capacity_control_split", "root");
        var tenant = source("capacity_tenant_split", "root");
        var legacy = source("capacity_legacy_split", "root");
        var env = Map.of("DEVFLOW_DATA_ISOLATION_MODE", "tenant-module",
                "DEVFLOW_MODULES_CAPACITY_ENABLED", "true",
                "SPRING_DATASOURCE_URL", MYSQL.getJdbcUrl().replace("/poccontrol", "/capacity_control_split"),
                "SPRING_DATASOURCE_USERNAME", "root", "SPRING_DATASOURCE_PASSWORD", PASSWORD);
        ControlSchemaMigration.run(env);
        ControlSchemaMigration.run(env);
        var key = new TenantModuleDataSources.Key(new TenantId("capacity-split"), "capacity");
        var sources = new TenantModuleDataSources(Map.of(key, tenant));
        TenantModuleSchemaMigration.migrate(sources, new PrintStream(new ByteArrayOutputStream()));
        TenantModuleSchemaMigration.migrate(sources, new PrintStream(new ByteArrayOutputStream()));
        var controlTables = new org.springframework.jdbc.core.JdbcTemplate(control).queryForList("SHOW TABLES", String.class);
        var tenantTables = new org.springframework.jdbc.core.JdbcTemplate(tenant).queryForList("SHOW TABLES", String.class);
        assertTrue(controlTables.contains("capacity_personal_revisions"));
        assertFalse(controlTables.contains("capacity_project_plans"));
        assertTrue(tenantTables.contains("capacity_project_plans"));
        assertFalse(tenantTables.contains("capacity_personal_revisions"));
        try (var admin = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", PASSWORD); var sql = admin.createStatement()) {
            sql.execute("CREATE USER 'capacity_control_runtime'@'%' IDENTIFIED BY '" + PASSWORD + "'");
            sql.execute("GRANT SELECT,INSERT,UPDATE ON capacity_control_split.capacity_owners TO 'capacity_control_runtime'@'%'");
            sql.execute("GRANT SELECT,INSERT ON capacity_control_split.capacity_personal_revisions TO 'capacity_control_runtime'@'%'");
            sql.execute("GRANT SELECT ON capacity_control_split.flyway_capacity_global_history TO 'capacity_control_runtime'@'%'");
        }
        var restricted = source("capacity_control_split", "capacity_control_runtime");
        var records = new DevFlowCoreConfiguration().personalCapacityRecords(restricted,
                new MockEnvironment().withProperty("devflow.data-isolation.mode", "tenant-module"));
        var person = new com.yunect.devflow.security.api.SubjectRef("local", "capacity-user", true);
        var date = java.time.LocalDate.of(2026, 12, 10);
        var record = records.save(person, date, java.util.UUID.randomUUID(), 0,
                new java.math.BigDecimal("8"), java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO, "");
        assertEquals(record, records.get(person, date));
        try (var connection = restricted.getConnection(); var sql = connection.createStatement()) {
            assertThrows(SQLException.class, () -> sql.execute("CREATE TABLE forbidden_ddl(id INT)"));
        }
        com.yunect.devflow.capacity.internal.CapacitySchemaMigrator.migrate(legacy);
        var legacySources = new TenantModuleDataSources(Map.of(key, legacy));
        assertThrows(IllegalStateException.class,
                () -> TenantModuleSchemaMigration.migrate(legacySources, new PrintStream(new ByteArrayOutputStream())));
        assertTrue(new org.springframework.jdbc.core.JdbcTemplate(legacy).queryForList("SHOW TABLES", String.class)
                .contains("capacity_personal_revisions"));
    }

    @Test
    void activeTenantsRequireEveryEnabledModuleButSuspendedTenantsDoNot() throws Exception {
        var control = source("poccontrol", "pocuser");
        com.yunect.devflow.tenant.internal.TenantSchemaMigrator.migrate(control);
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(control);
        jdbc.update("INSERT INTO tenant_registry VALUES ('coverage-a','A','ACTIVE',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        jdbc.update("INSERT INTO tenant_registry VALUES ('coverage-b','B','ACTIVE',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        jdbc.update("INSERT INTO tenant_registry VALUES ('coverage-s','S','SUSPENDED',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        var env = new MockEnvironment().withProperty("devflow.modules.requirement.enabled", "true")
                .withProperty("devflow.modules.time.enabled", "true");
        var keys = new java.util.HashSet<TenantModuleDataSources.Key>();
        for (var tenant : new String[] {"coverage-a", "coverage-b"})
            for (var module : new String[] {"project", "work-item", "requirement", "time"})
                keys.add(new TenantModuleDataSources.Key(new TenantId(tenant), module));
        TenantResourceCoverage.validate(control, keys, env);
        keys.remove(new TenantModuleDataSources.Key(new TenantId("coverage-b"), "time"));
        var failure = assertThrows(IllegalStateException.class, () -> TenantResourceCoverage.validate(control, keys, env));
        assertTrue(failure.getMessage().contains("coverage-b") && failure.getMessage().contains("time"));
        env.setProperty("devflow.modules.time.enabled", "false");
        TenantResourceCoverage.validate(control, keys, env);
        env.setProperty("devflow.modules.ai-runtime.enabled", "true");
        TenantResourceCoverage.validate(control, keys, env);
    }

    @Test
    void controlResourceMustNotReuseTenantDatabaseOrAccount() throws Exception {
        try (var admin = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", PASSWORD); var sql = admin.createStatement()) {
            sql.execute("CREATE DATABASE tenant_control_check");
            sql.execute("CREATE USER 'tenant_control_check'@'%' IDENTIFIED BY '" + PASSWORD + "'");
            sql.execute("GRANT SELECT ON tenant_control_check.* TO 'tenant_control_check'@'%'");
            sql.execute("GRANT SELECT ON poccontrol.* TO 'tenant_control_check'@'%'");
            sql.execute("GRANT SELECT ON tenant_control_check.* TO 'pocuser'@'%'");
        }
        var key = new TenantModuleDataSources.Key(new TenantId("check-tenant"), "project");
        var resources = Map.of(key, source("tenant_control_check", "tenant_control_check"));
        MySqlTenantResourceValidator.validateControl(source("poccontrol", "pocuser"), resources);
        assertThrows(IllegalStateException.class,
                () -> MySqlTenantResourceValidator.validateControl(source("tenant_control_check", "pocuser"), resources));
        assertThrows(IllegalStateException.class,
                () -> MySqlTenantResourceValidator.validateControl(source("poccontrol", "tenant_control_check"), resources));
        var env = new MockEnvironment().withProperty("spring.datasource.url", MYSQL.getJdbcUrl())
                .withProperty("spring.datasource.username", "pocuser").withProperty("spring.datasource.password", PASSWORD)
                .withProperty("devflow.data-isolation.max-connections", "1")
                .withProperty("devflow.data-isolation.resources[0].tenant", "check-tenant")
                .withProperty("devflow.data-isolation.resources[0].module", "project")
                .withProperty("devflow.data-isolation.resources[0].url", MYSQL.getJdbcUrl().replace("/poccontrol", "/tenant_control_check"))
                .withProperty("devflow.data-isolation.resources[0].username", "tenant_control_check")
                .withProperty("devflow.data-isolation.resources[0].password", PASSWORD)
                .withProperty("devflow.data-isolation.resources[0].max-pool-size", "1");
        var output = new ByteArrayOutputStream();
        TenantModuleResourceValidation.run(env, new PrintStream(output));
        assertTrue(output.toString(StandardCharsets.UTF_8).contains("including control"));
        assertFalse(output.toString(StandardCharsets.UTF_8).contains(PASSWORD));
        env.setProperty("spring.datasource.username", "tenant_control_check");
        assertThrows(IllegalStateException.class, () -> TenantModuleResourceValidation.run(env, new PrintStream(new ByteArrayOutputStream())));
    }

    @Test
    void migratesTwoTenantDatabasesAndKeepsRuntimeTablesSeparated() throws Exception {
        try (var admin = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", PASSWORD);
                var sql = admin.createStatement()) {
            for (String tenant : new String[] {"a", "b"}) {
                sql.execute("CREATE DATABASE `tenant_migration_" + tenant + "`");
                for (String module : new String[] {"project", "work"}) {
                    String account = "mig_" + tenant + "_" + module;
                    sql.execute("CREATE USER '" + account + "'@'%' IDENTIFIED BY '" + PASSWORD + "'");
                    sql.execute("GRANT ALL ON `tenant_migration_" + tenant + "`.* TO '" + account + "'@'%'");
                }
            }
        }
        var env = new MockEnvironment()
                .withProperty("devflow.data-isolation.mode", "tenant-module")
                .withProperty("devflow.migration.max-connections", "4");
        int index = 0;
        for (String tenant : new String[] {"a", "b"}) {
            for (String module : new String[] {"project", "work"}) {
                String prefix = "devflow.migration.resources[" + index++ + "].";
                env.withProperty(prefix + "tenant", "tenant-" + tenant)
                        .withProperty(prefix + "module", module.equals("work") ? "work-item" : module)
                        .withProperty(
                                prefix + "url",
                                MYSQL.getJdbcUrl().replace("/poccontrol", "/tenant_migration_" + tenant))
                        .withProperty(prefix + "username", "mig_" + tenant + "_" + module)
                        .withProperty(prefix + "password", PASSWORD)
                        .withProperty(prefix + "max-pool-size", "1");
            }
        }
        var output = new ByteArrayOutputStream();
        try (var printer = new PrintStream(output, true, StandardCharsets.UTF_8)) {
            TenantModuleSchemaMigration.run(env, printer);
            TenantModuleSchemaMigration.run(env, printer);
        }
        assertFalse(output.toString(StandardCharsets.UTF_8).contains(PASSWORD));
        try (var admin = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", PASSWORD);
                var sql = admin.createStatement()) {
            for (String tenant : new String[] {"a", "b"}) {
                for (String module : new String[] {"project", "work"}) {
                    String account = "run_" + tenant + "_" + module;
                    sql.execute("CREATE USER '" + account + "'@'%' IDENTIFIED BY '" + PASSWORD + "'");
                    sql.execute("GRANT SELECT ON `tenant_migration_" + tenant + "`."
                            + (module.equals("project") ? "project_grants" : "work_items") + " TO '" + account
                            + "'@'%'");
                }
            }
        }
        for (String tenant : new String[] {"a", "b"}) {
            String other = tenant.equals("a") ? "b" : "a";
            try (var c = source("tenant_migration_" + tenant, "run_" + tenant + "_project")
                            .getConnection();
                    var sql = c.createStatement()) {
                try (var rows = sql.executeQuery("SELECT * FROM project_grants")) {
                    assertFalse(rows.next());
                }
                assertDenied(() -> sql.executeQuery("SELECT * FROM work_items"));
                assertDenied(() -> sql.executeQuery("SELECT * FROM tenant_migration_" + other + ".project_grants"));
            }
            try (var c = source("tenant_migration_" + tenant, "run_" + tenant + "_work")
                            .getConnection();
                    var sql = c.createStatement()) {
                try (var rows = sql.executeQuery("SELECT * FROM work_items")) {
                    assertFalse(rows.next());
                }
                assertDenied(() -> sql.executeQuery("SELECT * FROM project_grants"));
                assertDenied(() -> sql.executeQuery("SELECT * FROM tenant_migration_" + other + ".work_items"));
            }
            try (var c = source("tenant_migration_" + tenant, "mig_" + tenant + "_project")
                            .getConnection();
                    var sql = c.createStatement();
                    var rows = sql.executeQuery(
                            "SELECT (SELECT COUNT(*) FROM flyway_project_schema_history WHERE success=1), (SELECT COUNT(*) FROM flyway_workitem_schema_history WHERE success=1)")) {
                assertTrue(rows.next());
                assertTrue(rows.getInt(1) > 1);
                assertTrue(rows.getInt(2) > 1);
            }
        }
    }

    @Test
    void sameTenantModulesCanShareDatabaseWithDistinctRestrictedAccounts() throws Exception {
        try (var admin = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", PASSWORD);
                var sql = admin.createStatement()) {
            sql.execute("CREATE DATABASE tenant_shared_poc");
            sql.execute("CREATE TABLE tenant_shared_poc.project_private (id INT)");
            sql.execute("CREATE TABLE tenant_shared_poc.work_private (id INT)");
            sql.execute("CREATE USER 'tenant_project_poc'@'%' IDENTIFIED BY '" + PASSWORD + "'");
            sql.execute("CREATE USER 'tenant_work_poc'@'%' IDENTIFIED BY '" + PASSWORD + "'");
            sql.execute("GRANT SELECT ON tenant_shared_poc.project_private TO 'tenant_project_poc'@'%'");
            sql.execute("GRANT SELECT ON tenant_shared_poc.work_private TO 'tenant_work_poc'@'%'");
        }
        var tenant = new TenantId("shared-poc");
        var project = source("tenant_shared_poc", "tenant_project_poc");
        var work = source("tenant_shared_poc", "tenant_work_poc");
        var first = new TenantModuleDataSources.Key(tenant, "project");
        var second = new TenantModuleDataSources.Key(tenant, "work-item");
        assertNotNull(TenantModuleDataSources.withVerifiedMySqlIdentities(Map.of(first, project, second, work)));
        assertThrows(
                IllegalStateException.class,
                () -> TenantModuleDataSources.withVerifiedMySqlIdentities(
                        Map.of(first, project, second, source("tenant_shared_poc", "tenant_project_poc"))));
        assertThrows(
                IllegalStateException.class,
                () -> TenantModuleDataSources.withVerifiedMySqlIdentities(Map.of(
                        first,
                        project,
                        new TenantModuleDataSources.Key(new TenantId("another-poc"), "work-item"),
                        work)));
        try (var c = project.getConnection();
                var sql = c.createStatement()) {
            try (var rows = sql.executeQuery("SELECT * FROM project_private")) {
                assertFalse(rows.next());
            }
            assertDenied(() -> sql.executeQuery("SELECT * FROM work_private"));
        }
        try (var c = work.getConnection();
                var sql = c.createStatement()) {
            try (var rows = sql.executeQuery("SELECT * FROM work_private")) {
                assertFalse(rows.next());
            }
            assertDenied(() -> sql.executeQuery("SELECT * FROM project_private"));
        }
    }

    private static DriverManagerDataSource source(String database, String user) {
        return new DriverManagerDataSource(MYSQL.getJdbcUrl().replace("/poccontrol", "/" + database), user, PASSWORD);
    }

    private static void assertDenied(SqlOperation operation) {
        SQLException failure = assertThrows(SQLException.class, operation::run);
        assertTrue(failure.getErrorCode() == 1142 || failure.getErrorCode() == 1044);
    }

    @FunctionalInterface
    private interface SqlOperation {
        void run() throws SQLException;
    }
}
