package com.yunect.devflow.app;

import java.sql.DriverManager;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
class RestrictedDatabaseStartupTest {
    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
    @org.springframework.context.annotation.Profile("migration-test-oidc")
    static class TestOidc {
        @org.springframework.context.annotation.Bean
        org.yunect.foundation.oidc.TrustedOidcTransport transport() {
            var transport = org.mockito.Mockito.mock(org.yunect.foundation.oidc.TrustedOidcTransport.class);
            org.mockito.Mockito.when(transport.restTemplate()).thenReturn(new org.springframework.web.client.RestTemplate());
            return transport;
        }
    }
    private static final String PASSWORD = "only-for-startup-test";
    @Container
    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13")
            .withDatabaseName("runtime_permissions").withUsername("migration_user").withPassword(PASSWORD);

    @Test
    void migrationRequiresExplicitCredentialsAndSharedMode() {
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> CoreSchemaMigration.run(java.util.Map.of()));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> CoreSchemaMigration.run(java.util.Map.of("DEVFLOW_DATA_ISOLATION_MODE", "tenant-module")));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> CoreSchemaMigration.run(java.util.Map.of("SPRING_DATASOURCE_URL", "jdbc:h2:mem:test")));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> CoreSchemaMigration.parseModules("core,time,unknown"));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> CoreSchemaMigration.parseModules("time"));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> CoreSchemaMigration.parseModules("core,time,time"));
    }

    @Test
    void allSelectedModuleMigrationsAreRepeatableAndUsableWithDmlOnly(@org.junit.jupiter.api.io.TempDir java.nio.file.Path attachmentRoot) throws Exception {
        try (var admin = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", PASSWORD);
             var statement = admin.createStatement()) {
            statement.execute("CREATE DATABASE runtime_all_modules");
            statement.execute("CREATE USER 'runtime_all'@'%' IDENTIFIED BY 'only-for-startup-test'");
            statement.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON runtime_all_modules.* TO 'runtime_all'@'%'");
        }
        var url = MYSQL.getJdbcUrl().replace("/runtime_permissions", "/runtime_all_modules");
        var modules = CoreSchemaMigration.parseModules("core,requirement,time,personal-workbench,baseline,release,weekly,capacity,test-management,design-artifact,attachments,code-reference,ai-runtime");
        var adminSource = new org.springframework.jdbc.datasource.DriverManagerDataSource(url, "root", PASSWORD);
        CoreSchemaMigration.migrate(adminSource, modules);
        var runtime = new org.springframework.jdbc.datasource.DriverManagerDataSource(url, "runtime_all", PASSWORD);
        CoreSchemaMigration.migrate(runtime, modules);
        try (var connection = adminSource.getConnection(); var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT table_name FROM information_schema.tables WHERE table_schema='runtime_all_modules' AND table_name LIKE 'flyway%history'")) {
            var histories = new java.util.HashSet<String>();
            while (rows.next()) histories.add(rows.getString(1));
            assertThat(histories).contains("flyway_schema_history", "flyway_project_schema_history", "flyway_workitem_schema_history",
                    "flyway_requirement_schema_history", "flyway_time_schema_history", "flyway_personal_schema_history",
                    "flyway_baseline_schema_history", "flyway_release_schema_history", "flyway_weekly_schema_history",
                    "flyway_capacity_schema_history", "flyway_test_management_history", "flyway_design_artifact_history",
                    "flyway_attachment_history", "flyway_code_reference_history", "flyway_ai_schema_history");
        }
        app(url, "runtime_all", PASSWORD).withUserConfiguration(TestOidc.class).withPropertyValues(
                "spring.profiles.active=migration-test-oidc", "yun.oidc.mode=resource-server",
                "yun.oidc.issuer=https://identity.example.test", "yun.oidc.audience=devflow",
                "yun.oidc.jwk-set-uri=https://identity.example.test/jwks",
                "devflow.project.api.enabled=true", "devflow.work-item.api.enabled=true", "devflow.requirement.api.enabled=true",
                "devflow.modules.requirement.enabled=true", "devflow.modules.time.enabled=true",
                "devflow.modules.personal-workbench.enabled=true", "devflow.modules.baseline.enabled=true",
                "devflow.modules.release.enabled=true", "devflow.modules.weekly.enabled=true", "devflow.modules.capacity.enabled=true",
                "devflow.modules.test-management.enabled=true", "devflow.modules.design-artifact.enabled=true",
                "devflow.modules.attachments.enabled=true", "devflow.modules.code-reference.enabled=true",
                "devflow.attachments.local-root=" + attachmentRoot.toAbsolutePath(),
                "devflow.weekly.zone=Asia/Shanghai", "devflow.weekly.capture.start=00:00", "devflow.weekly.capture.duration=P7D",
                "devflow.weekly.generation.start=00:00", "devflow.weekly.generation.duration=P7D")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(com.yunect.devflow.test.internal.TestManagementService.class);
                    assertThat(context).hasSingleBean(com.yunect.devflow.design.internal.DesignArtifactService.class);
                    assertThat(context).hasSingleBean(com.yunect.devflow.attachment.internal.WorkItemAttachmentService.class);
                    assertThat(context).hasSingleBean(com.yunect.devflow.release.api.ReleaseReviewPort.class);
                    assertThat(context).hasSingleBean(com.yunect.devflow.time.internal.JdbcTimeEntryService.class);
                    assertThat(context).doesNotHaveBean(com.yunect.devflow.ai.internal.AiRunService.class);
                    var tenant = new com.yunect.devflow.security.api.TenantId("restricted-workflow");
                    context.getBean(com.yunect.devflow.tenant.api.TenantRegistryAdminPort.class)
                            .register(new com.yunect.devflow.tenant.api.RegisterTenantCommand(tenant, "Test"));
                    var jdbc = new org.springframework.jdbc.core.JdbcTemplate(context.getBean(javax.sql.DataSource.class));
                    var issuer = "https://identity.example.test";
                    jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)", tenant.value(), issuer, "developer", "ACTIVE");
                    for (var action : java.util.List.of("VIEW", "CREATE_WORK_ITEM", "UPDATE_WORK_ITEM", "EDIT_REQUIREMENT", "LOG_TIME"))
                        jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "project", issuer, "developer", action);
                    var project = new com.yunect.devflow.project.api.ProjectRef(tenant, "project");
                    var actor = new com.yunect.devflow.security.api.TrustedRequestContext(
                            new com.yunect.devflow.security.api.SubjectRef(issuer, "developer", true), tenant, "test");
                    var requirementId = java.util.UUID.randomUUID();
                    var requirements = context.getBean(com.yunect.devflow.requirement.internal.RequirementService.class);
                    requirements.create(actor, requirementId, project, "Test requirement", "Description");
                    assertThat(requirements.getCurrent(actor, project, requirementId).title()).isEqualTo("Test requirement");
                    var workItems = context.getBean(com.yunect.devflow.workitem.api.IdempotentWorkItemCommandService.class);
                    var item = workItems.create(actor, new com.yunect.devflow.workitem.api.CreateWorkItemCommand(project, "Test task"));
                    var time = context.getBean(com.yunect.devflow.time.api.TimeEntryService.class);
                    time.record(actor, project, new com.yunect.devflow.time.api.TimeEntryCommand(java.util.UUID.randomUUID(),
                            item.id(), java.time.LocalDate.of(2026, 12, 1), java.math.BigDecimal.ONE, "Development", ""));
                    assertThat(time.mine(actor, project)).hasSize(1);
                });
    }

    @Test
    void addingModulesToPopulatedCorePreservesExistingData() throws Exception {
        try (var admin = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", PASSWORD);
             var statement = admin.createStatement()) {
            statement.execute("CREATE DATABASE runtime_existing_core");
        }
        var url = MYSQL.getJdbcUrl().replace("/runtime_permissions", "/runtime_existing_core");
        var source = new org.springframework.jdbc.datasource.DriverManagerDataSource(url, "root", PASSWORD);
        CoreSchemaMigration.migrate(source);
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(source);
        jdbc.update("INSERT INTO tenant_registry VALUES (?, ?, 'ACTIVE', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))", "existing-tenant", "Existing tenant");
        jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)", "existing-tenant", "issuer", "user", "ACTIVE");

        var modules = CoreSchemaMigration.parseModules("core,requirement,time");
        CoreSchemaMigration.migrate(source, modules);
        CoreSchemaMigration.migrate(source, modules);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tenant_memberships WHERE tenant_id = ? AND subject_id = ?",
                Integer.class, "existing-tenant", "user")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name IN ('requirement_heads', 'time_entries')",
                Integer.class)).isEqualTo(2);
    }

    @Test
    void missingOptionalMigrationBlocksRestrictedStartupUntilMigrated() throws Exception {
        try (var admin = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", PASSWORD);
             var statement = admin.createStatement()) {
            statement.execute("CREATE DATABASE runtime_missing_time");
            statement.execute("CREATE USER 'runtime_missing_time'@'%' IDENTIFIED BY 'only-for-startup-test'");
            statement.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON runtime_missing_time.* TO 'runtime_missing_time'@'%'");
        }
        var url = MYSQL.getJdbcUrl().replace("/runtime_permissions", "/runtime_missing_time");
        var source = new org.springframework.jdbc.datasource.DriverManagerDataSource(url, "root", PASSWORD);
        CoreSchemaMigration.migrate(source);
        var runtime = app(url, "runtime_missing_time", PASSWORD)
                .withUserConfiguration(TestOidc.class)
                .withPropertyValues("devflow.modules.time.enabled=true",
                        "spring.profiles.active=migration-test-oidc", "yun.oidc.mode=resource-server",
                        "yun.oidc.issuer=https://identity.example.test", "yun.oidc.audience=devflow",
                        "yun.oidc.jwk-set-uri=https://identity.example.test/jwks");
        runtime.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(java.sql.SQLException.class);
        });
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(source);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'time_entries'", Integer.class)).isZero();

        CoreSchemaMigration.migrate(source, CoreSchemaMigration.parseModules("core,time"));
        runtime.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(com.yunect.devflow.time.api.TimeEntryService.class);
        });
    }

    @Test
    void selectedOptionalModulesMigrateAndOtherModulesStayUntouched() throws Exception {
        try (var admin = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", PASSWORD);
             var statement = admin.createStatement()) {
            statement.execute("CREATE DATABASE runtime_selected");
            statement.execute("CREATE USER 'runtime_selected'@'%' IDENTIFIED BY 'only-for-startup-test'");
            statement.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON runtime_selected.* TO 'runtime_selected'@'%'");
        }
        var url = MYSQL.getJdbcUrl().replace("/runtime_permissions", "/runtime_selected");
        var modules = CoreSchemaMigration.parseModules("core,requirement,time");
        var environment = java.util.Map.of("SPRING_DATASOURCE_URL", url, "SPRING_DATASOURCE_USERNAME", "root", "SPRING_DATASOURCE_PASSWORD", PASSWORD);
        CoreSchemaMigration.run(environment, modules);
        CoreSchemaMigration.run(environment, modules);
        try (var connection = DriverManager.getConnection(url, "root", PASSWORD);
             var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT table_name FROM information_schema.tables WHERE table_schema='runtime_selected'")) {
            var tables = new java.util.HashSet<String>();
            while (rows.next()) tables.add(rows.getString(1));
            assertThat(tables).contains("requirement_heads", "time_entries").doesNotContain("test_cases");
        }
        app(url, "runtime_selected", PASSWORD)
                .withUserConfiguration(TestOidc.class)
                .withPropertyValues("devflow.modules.requirement.enabled=true", "devflow.modules.time.enabled=true",
                        "spring.profiles.active=migration-test-oidc", "yun.oidc.mode=resource-server",
                        "yun.oidc.issuer=https://identity.example.test", "yun.oidc.audience=devflow",
                        "yun.oidc.jwk-set-uri=https://identity.example.test/jwks")
                .run(context -> assertThat(context).hasNotFailed());
    }

    private WebApplicationContextRunner app(String username, String password) {
        return app(MYSQL.getJdbcUrl(), username, password);
    }

    private WebApplicationContextRunner app(String url, String username, String password) {
        return new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class)
                .withPropertyValues("spring.datasource.url=" + url,
                        "spring.datasource.username=" + username, "spring.datasource.password=" + password,
                        "devflow.authorization.mode=database");
    }

    @Test
    void alreadyMigratedDatabaseStartsWithDmlOnlyAndDeniesDdl() throws Exception {
        var migrationSource = new org.springframework.jdbc.datasource.DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), PASSWORD);
        CoreSchemaMigration.migrate(migrationSource);
        CoreSchemaMigration.migrate(migrationSource);
        try (var admin = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", PASSWORD);
             var statement = admin.createStatement()) {
            statement.execute("CREATE USER 'runtime_only'@'%' IDENTIFIED BY 'only-for-startup-test'");
            statement.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON runtime_permissions.* TO 'runtime_only'@'%'");
        }
        try (var runtime = DriverManager.getConnection(MYSQL.getJdbcUrl(), "runtime_only", PASSWORD);
             var statement = runtime.createStatement()) {
            org.junit.jupiter.api.Assertions.assertThrows(java.sql.SQLException.class,
                    () -> statement.execute("CREATE TABLE must_not_exist (id INT)"));
        }
        app("runtime_only", PASSWORD).run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void unmigratedDatabaseCannotStartWithDmlOnly() throws Exception {
        try (var admin = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", PASSWORD);
             var statement = admin.createStatement()) {
            statement.execute("CREATE DATABASE runtime_unmigrated");
            statement.execute("CREATE USER 'runtime_unmigrated'@'%' IDENTIFIED BY 'only-for-startup-test'");
            statement.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON runtime_unmigrated.* TO 'runtime_unmigrated'@'%'");
        }
        var url = MYSQL.getJdbcUrl().replace("/runtime_permissions", "/runtime_unmigrated");
        app(url, "runtime_unmigrated", PASSWORD).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(java.sql.SQLException.class);
        });
        try (var admin = DriverManager.getConnection(url, "root", PASSWORD);
             var statement = admin.createStatement();
             var rows = statement.executeQuery("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='runtime_unmigrated'")) {
            assertThat(rows.next()).isTrue();
            assertThat(rows.getLong(1)).isZero();
        }
    }
}
