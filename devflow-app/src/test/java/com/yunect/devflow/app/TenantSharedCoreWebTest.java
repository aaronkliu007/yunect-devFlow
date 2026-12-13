package com.yunect.devflow.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.yunect.devflow.project.internal.ProjectSchemaMigrator;
import com.yunect.devflow.personal.internal.PersonalSchemaMigrator;
import com.yunect.devflow.release.internal.ReleaseSchemaMigrator;
import com.yunect.devflow.requirement.internal.RequirementSchemaMigrator;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.local.*;
import com.yunect.devflow.test.internal.TestManagementSchemaMigrator;
import com.yunect.devflow.time.internal.TimeSchemaMigrator;
import com.yunect.devflow.workitem.internal.WorkItemSchemaMigrator;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/** Runs the real local isolation profile; pilot and production remain gated. */
@Testcontainers
class TenantSharedCoreWebTest {
    private static final String PASSWORD = "shared_web_test_password";

    @Container
    static final MySQLContainer DB = new MySQLContainer("mysql:8.4.13")
            .withDatabaseName("sharedcontrol")
            .withUsername("sharedcontrol")
            .withPassword(PASSWORD);

    private DriverManagerDataSource source(String schema, String user) {
        return new DriverManagerDataSource(DB.getJdbcUrl().replace("/sharedcontrol", "/" + schema), user, PASSWORD);
    }

    private Set<String> tables(DataSource source) {
        return new HashSet<>(new JdbcTemplate(source)
                .queryForList(
                        "SELECT table_name FROM information_schema.tables WHERE table_schema=DATABASE()",
                        String.class));
    }

    @Test
    void localAccountCreatesProjectAndCompletesTaskWithRestrictedModuleAccounts(@org.junit.jupiter.api.io.TempDir java.nio.file.Path configDir) throws Exception {
        try (var admin = DriverManager.getConnection(DB.getJdbcUrl(), "root", PASSWORD);
                var sql = admin.createStatement()) {
            sql.execute("CREATE DATABASE shared_web");
            sql.execute("CREATE USER 'shared_project'@'%' IDENTIFIED BY '" + PASSWORD + "'");
            sql.execute("CREATE USER 'shared_work'@'%' IDENTIFIED BY '" + PASSWORD + "'");
            sql.execute("CREATE USER 'shared_req'@'%' IDENTIFIED BY '" + PASSWORD + "'");
            sql.execute("CREATE DATABASE shared_web_b");
            sql.execute("CREATE USER 'control_runtime'@'%' IDENTIFIED BY '" + PASSWORD + "'");
            sql.execute("CREATE USER 'shared_project_b'@'%' IDENTIFIED BY '" + PASSWORD + "'");
            sql.execute("CREATE USER 'shared_work_b'@'%' IDENTIFIED BY '" + PASSWORD + "'");
            sql.execute("CREATE USER 'shared_req_b'@'%' IDENTIFIED BY '" + PASSWORD + "'");
            for (var user : List.of(
                    "shared_test",
                    "shared_design",
                    "shared_design_b",
                    "shared_time",
                    "shared_release",
                    "shared_capacity",
                    "shared_personal",
                    "shared_test_b",
                    "shared_time_b",
                    "shared_release_b", "shared_personal_b", "shared_capacity_b",
                    "shared_attach", "shared_code", "shared_baseline", "shared_weekly",
                    "shared_attach_b", "shared_code_b", "shared_baseline_b", "shared_weekly_b")) sql.execute("CREATE USER '" + user + "'@'%' IDENTIFIED BY '" + PASSWORD + "'");
        }
        var migration = source("shared_web", "root");
        ProjectSchemaMigrator.migrate(migration);
        var projectTables = tables(migration);
        WorkItemSchemaMigrator.migrate(migration);
        var workTables = tables(migration);
        workTables.removeAll(projectTables);
        var beforeRequirement = tables(migration);
        RequirementSchemaMigrator.migrate(migration);
        var requirementTables = tables(migration);
        requirementTables.removeAll(beforeRequirement);
        var beforeTest = tables(migration);
        TestManagementSchemaMigrator.migrate(migration);
        var testTables = tables(migration);
        testTables.removeAll(beforeTest);
        var beforeTime = tables(migration);
        TimeSchemaMigrator.migrate(migration);
        var timeTables = tables(migration);
        timeTables.removeAll(beforeTime);
        var beforeRelease = tables(migration);
        ReleaseSchemaMigrator.migrate(migration);
        var releaseTables = tables(migration);
        releaseTables.removeAll(beforeRelease);
        assertThat(releaseTables).contains("release_review_disposition_heads", "release_review_disposition_events");
        var beforePersonal = tables(migration);
        PersonalSchemaMigrator.migrateTenant(migration);
        var personalTables = tables(migration);
        personalTables.removeAll(beforePersonal);
        assertThat(personalTables).contains("personal_deferred_work")
                .doesNotContain("workbench_preferences", "personal_order_heads");
        var beforeCapacity = tables(migration);
        com.yunect.devflow.capacity.internal.CapacitySchemaMigrator.migrateTenant(migration);
        var capacityTables = tables(migration);
        capacityTables.removeAll(beforeCapacity);
        var beforeDesign = tables(migration);
        com.yunect.devflow.design.internal.DesignArtifactSchemaMigrator.migrate(migration);
        var designTables = tables(migration);
        designTables.removeAll(beforeDesign);
        var beforeAttachment = tables(migration);
        com.yunect.devflow.attachment.internal.AttachmentSchemaMigrator.migrate(migration);
        var attachmentTables = tables(migration); attachmentTables.removeAll(beforeAttachment);
        var beforeCode = tables(migration);
        com.yunect.devflow.code.internal.CodeReferenceSchemaMigrator.migrate(migration);
        var codeTables = tables(migration); codeTables.removeAll(beforeCode);
        var beforeBaseline = tables(migration);
        com.yunect.devflow.baseline.internal.BaselineSchemaMigrator.migrate(migration);
        var baselineTables = tables(migration); baselineTables.removeAll(beforeBaseline);
        var beforeWeekly = tables(migration);
        com.yunect.devflow.weekly.internal.WeeklySchemaMigrator.migrate(migration);
        var weeklyTables = tables(migration); weeklyTables.removeAll(beforeWeekly);
        var migrationB = source("shared_web_b", "root");
        ProjectSchemaMigrator.migrate(migrationB);
        WorkItemSchemaMigrator.migrate(migrationB);
        RequirementSchemaMigrator.migrate(migrationB);
        TestManagementSchemaMigrator.migrate(migrationB);
        TimeSchemaMigrator.migrate(migrationB);
        ReleaseSchemaMigrator.migrate(migrationB);
        PersonalSchemaMigrator.migrateTenant(migrationB);
        com.yunect.devflow.capacity.internal.CapacitySchemaMigrator.migrateTenant(migrationB);
        com.yunect.devflow.design.internal.DesignArtifactSchemaMigrator.migrate(migrationB);
        com.yunect.devflow.attachment.internal.AttachmentSchemaMigrator.migrate(migrationB);
        com.yunect.devflow.code.internal.CodeReferenceSchemaMigrator.migrate(migrationB);
        com.yunect.devflow.baseline.internal.BaselineSchemaMigrator.migrate(migrationB);
        com.yunect.devflow.weekly.internal.WeeklySchemaMigrator.migrate(migrationB);
        try (var admin = DriverManager.getConnection(DB.getJdbcUrl(), "root", PASSWORD);
                var sql = admin.createStatement()) {
            for (var table : projectTables)
                if (!table.startsWith("flyway_"))
                    sql.execute(
                            "GRANT SELECT,INSERT,UPDATE,DELETE ON shared_web.`" + table + "` TO 'shared_project'@'%'");
            for (var table : workTables)
                if (!table.startsWith("flyway_"))
                    sql.execute("GRANT SELECT,INSERT,UPDATE,DELETE ON shared_web.`" + table + "` TO 'shared_work'@'%'");
            for (var table : requirementTables)
                if (!table.startsWith("flyway_"))
                    sql.execute("GRANT SELECT,INSERT,UPDATE,DELETE ON shared_web.`" + table + "` TO 'shared_req'@'%'");
            for (var table : projectTables)
                if (!table.startsWith("flyway_"))
                    sql.execute("GRANT SELECT,INSERT,UPDATE,DELETE ON shared_web_b.`" + table
                            + "` TO 'shared_project_b'@'%'");
            for (var table : workTables)
                if (!table.startsWith("flyway_"))
                    sql.execute(
                            "GRANT SELECT,INSERT,UPDATE,DELETE ON shared_web_b.`" + table + "` TO 'shared_work_b'@'%'");
            for (var table : requirementTables)
                if (!table.startsWith("flyway_"))
                    sql.execute(
                            "GRANT SELECT,INSERT,UPDATE,DELETE ON shared_web_b.`" + table + "` TO 'shared_req_b'@'%'");
            for (var schema : List.of("shared_web", "shared_web_b")) {
                var suffix = schema.endsWith("_b") ? "_b" : "";
                for (var entry : Map.of("shared_project", "flyway_project_schema_history",
                                "shared_work", "flyway_workitem_schema_history",
                                "shared_req", "flyway_requirement_schema_history",
                                "shared_test", "flyway_test_management_history",
                                "shared_time", "flyway_time_schema_history",
                                "shared_release", "flyway_release_schema_history",
                                "shared_personal", "flyway_personal_tenant_history",
                                "shared_capacity", "flyway_capacity_tenant_history",
                                "shared_design", "flyway_design_artifact_history").entrySet())
                    sql.execute("GRANT SELECT ON " + schema + ".`" + entry.getValue() + "` TO '"
                            + entry.getKey() + suffix + "'@'%'");
                for (var entry : Map.of("shared_attach", "flyway_attachment_history", "shared_code", "flyway_code_reference_history",
                                "shared_baseline", "flyway_baseline_schema_history", "shared_weekly", "flyway_weekly_schema_history").entrySet())
                    sql.execute("GRANT SELECT ON " + schema + ".`" + entry.getValue() + "` TO '" + entry.getKey() + suffix + "'@'%'");
                for (var entry : Map.of(
                                "shared_test", testTables, "shared_time", timeTables, "shared_release", releaseTables, "shared_personal", personalTables, "shared_capacity", capacityTables, "shared_design", designTables,
                                "shared_attach", attachmentTables, "shared_code", codeTables, "shared_baseline", baselineTables, "shared_weekly", weeklyTables)
                        .entrySet())
                    for (var table : entry.getValue())
                        if (!table.startsWith("flyway_"))
                            sql.execute("GRANT SELECT,INSERT,UPDATE,DELETE ON " + schema + ".`" + table + "` TO '"
                                    + entry.getKey() + suffix + "'@'%'");
            }
        }
        // Verify every migrated business table, not just one representative per module.
        var moduleTables = new HashMap<>(Map.of(
                "shared_project", projectTables, "shared_work", workTables,
                "shared_req", requirementTables, "shared_test", testTables,
                "shared_time", timeTables, "shared_release", releaseTables,
                "shared_personal", personalTables, "shared_capacity", capacityTables, "shared_design", designTables));
        moduleTables.put("shared_attach", attachmentTables);
        moduleTables.put("shared_code", codeTables);
        moduleTables.put("shared_baseline", baselineTables);
        moduleTables.put("shared_weekly", weeklyTables);
        var allBusinessTables = new HashSet<String>();
        for (var owner : moduleTables.entrySet()) {
            assertTrue(owner.getValue().stream().anyMatch(table -> !table.startsWith("flyway_")), owner.getKey());
            for (var table : owner.getValue())
                if (!table.startsWith("flyway_")) assertTrue(allBusinessTables.add(table), "duplicate table ownership: " + table);
        }
        var columns = new java.util.HashMap<String,String>();
        var migrationJdbc = new JdbcTemplate(migration);
        for (var table : allBusinessTables) {
            var candidates = migrationJdbc.queryForList("SELECT column_name FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name=? AND extra NOT LIKE '%GENERATED%' ORDER BY ordinal_position", String.class, table);
            assertFalse(candidates.isEmpty(), "no writable column: " + table);
            columns.put(table, candidates.getFirst().replace("`", "``"));
        }
        for (var schema : List.of("shared_web", "shared_web_b")) {
            String suffix = schema.endsWith("_b") ? "_b" : "";
            String otherSchema = suffix.isEmpty() ? "shared_web_b" : "shared_web";
            for (var owner : moduleTables.entrySet()) {
                try (var connection = source(schema, owner.getKey() + suffix).getConnection();
                     var sql = connection.createStatement()) {
                    for (var table : owner.getValue()) {
                        if (table.startsWith("flyway_")) continue;
                        try (var own = sql.executeQuery("SELECT 1 FROM `" + table + "` LIMIT 0")) { assertNotNull(own); }
                        assertEquals(0, sql.executeUpdate("UPDATE `" + table + "` SET `" + columns.get(table) + "`=`" + columns.get(table) + "` WHERE 1=0"));
                        assertEquals(0, sql.executeUpdate("DELETE FROM `" + table + "` WHERE 1=0"));
                        try (var plan = sql.executeQuery("EXPLAIN INSERT INTO `" + table + "` (`" + columns.get(table) + "`) VALUES (NULL)")) { assertNotNull(plan); }
                        var insertDenied = assertThrows(SQLException.class, () -> sql.executeQuery("EXPLAIN INSERT INTO `" + otherSchema + "`.`" + table + "` (`" + columns.get(table) + "`) VALUES (NULL)"), owner.getKey() + " can insert into another tenant's " + table);
                        assertTrue(insertDenied.getErrorCode() == 1142 || insertDenied.getErrorCode() == 1044, "unexpected MySQL error: " + insertDenied.getErrorCode());
                        var denied = assertThrows(SQLException.class, () -> sql.executeQuery("SELECT 1 FROM `" + otherSchema + "`.`" + table + "` LIMIT 0"),
                                owner.getKey() + " can read another tenant's " + table);
                        assertTrue(denied.getErrorCode() == 1142 || denied.getErrorCode() == 1044, "unexpected MySQL error: " + denied.getErrorCode());
                        for (var command : List.of("UPDATE `" + otherSchema + "`.`" + table + "` SET `" + columns.get(table) + "`=`" + columns.get(table) + "` WHERE 1=0", "DELETE FROM `" + otherSchema + "`.`" + table + "` WHERE 1=0")) {
                            var writeDenied = assertThrows(SQLException.class, () -> sql.executeUpdate(command), owner.getKey() + " can modify another tenant's " + table);
                            assertTrue(writeDenied.getErrorCode() == 1142 || writeDenied.getErrorCode() == 1044, "unexpected MySQL error: " + writeDenied.getErrorCode());
                        }
                    }
                    for (var other : moduleTables.entrySet()) {
                        if (owner.getKey().equals(other.getKey())) continue;
                        for (var table : other.getValue()) {
                            if (table.startsWith("flyway_")) continue;
                            var denied = assertThrows(SQLException.class, () -> sql.executeQuery("SELECT 1 FROM `" + table + "` LIMIT 0"),
                                    owner.getKey() + " can read " + other.getKey() + " table " + table);
                            assertEquals(1142, denied.getErrorCode(), "unexpected MySQL error reading " + table);
                            var insertDenied = assertThrows(SQLException.class, () -> sql.executeQuery("EXPLAIN INSERT INTO `" + table + "` (`" + columns.get(table) + "`) VALUES (NULL)"), owner.getKey() + " can insert into " + other.getKey() + " table " + table);
                            assertEquals(1142, insertDenied.getErrorCode(), "unexpected MySQL error inserting into " + table);
                            for (var command : List.of("UPDATE `" + table + "` SET `" + columns.get(table) + "`=`" + columns.get(table) + "` WHERE 1=0", "DELETE FROM `" + table + "` WHERE 1=0")) {
                                var writeDenied = assertThrows(SQLException.class, () -> sql.executeUpdate(command), owner.getKey() + " can modify " + other.getKey() + " table " + table);
                                assertEquals(1142, writeDenied.getErrorCode(), "unexpected MySQL error modifying " + table);
                            }
                        }
                    }
                }
            }
        }
        var tenant = new TenantId("team");
        var project = source("shared_web", "shared_project");
        var work = source("shared_web", "shared_work");
        var controlEnvironment = Map.of(
                "SPRING_DATASOURCE_URL",
                DB.getJdbcUrl(),
                "SPRING_DATASOURCE_USERNAME",
                DB.getUsername(),
                "SPRING_DATASOURCE_PASSWORD",
                PASSWORD,
                "DEVFLOW_DATA_ISOLATION_MODE",
                "tenant-module",
                "DEVFLOW_MODULES_PERSONAL_WORKBENCH_ENABLED",
                "true", "DEVFLOW_MODULES_CAPACITY_ENABLED", "true");
        ControlSchemaMigration.run(controlEnvironment);
        ControlSchemaMigration.run(controlEnvironment);
        var controlTables = tables(source("sharedcontrol", DB.getUsername()));
        assertThat(controlTables)
                .contains("tenant_registry", "local_accounts", "workbench_preferences", "personal_order_heads")
                .doesNotContain("project_grants", "work_items", "requirement_heads", "personal_deferred_work");
        try (var admin = DriverManager.getConnection(DB.getJdbcUrl(), "root", PASSWORD); var sql = admin.createStatement()) {
            for (var table : controlTables) {
                var privileges = table.startsWith("flyway_") ? "SELECT" : "SELECT,INSERT,UPDATE,DELETE";
                sql.execute("GRANT " + privileges + " ON sharedcontrol.`" + table + "` TO 'control_runtime'@'%'");
            }
        }
        try (var c = source("sharedcontrol", "control_runtime").getConnection(); var sql = c.createStatement()) {
            assertThrows(SQLException.class, () -> sql.execute("CREATE TABLE must_not_exist(id INT)"));
        }
        var resourceProperties = new ArrayList<String>();
        resourceProperties.add("devflow.data-isolation.max-connections=26");
        int index = 0;
        for (var tenantName : List.of("team", "team-b")) {
            var suffix = tenantName.equals("team-b") ? "_b" : "";
            var moduleAccounts = new HashMap<>(Map.of(
                            "project",
                            "shared_project",
                            "work-item",
                            "shared_work",
                            "requirement",
                            "shared_req",
                            "test-management",
                            "shared_test",
                            "time",
                            "shared_time",
                            "release",
                            "shared_release", "personal-workbench", "shared_personal", "capacity", "shared_capacity", "design-artifact", "shared_design"));
            moduleAccounts.put("attachments", "shared_attach");
            moduleAccounts.put("code-reference", "shared_code");
            moduleAccounts.put("baseline", "shared_baseline");
            moduleAccounts.put("weekly", "shared_weekly");
            for (var entry : moduleAccounts.entrySet()) {
                var prefix = "devflow.data-isolation.resources[" + index++ + "].";
                resourceProperties.add(prefix + "tenant=" + tenantName);
                resourceProperties.add(prefix + "module=" + entry.getKey());
                resourceProperties.add(
                        prefix + "url=" + DB.getJdbcUrl().replace("/sharedcontrol", "/shared_web" + suffix));
                resourceProperties.add(prefix + "username=" + entry.getValue() + suffix);
                resourceProperties.add(prefix + "password=" + PASSWORD);
                resourceProperties.add(prefix + "max-pool-size=1");
            }
        }
        var standaloneProperties = new ArrayList<>(resourceProperties);
        standaloneProperties.addAll(List.of("devflow.data-isolation.mode=tenant-module", "devflow.project.api.enabled=true",
                "devflow.work-item.api.enabled=true", "devflow.modules.requirement.enabled=true",
                "devflow.modules.test-management.enabled=true", "devflow.modules.time.enabled=true",
                "devflow.modules.release.enabled=true", "devflow.modules.capacity.enabled=true",
                "devflow.modules.personal-workbench.enabled=true", "devflow.modules.design-artifact.enabled=true",
                "devflow.modules.attachments.enabled=true", "devflow.modules.code-reference.enabled=true",
                "devflow.modules.baseline.enabled=true", "devflow.modules.weekly.enabled=true",
                "devflow.weekly.zone=Asia/Shanghai", "devflow.weekly.capture.start=00:00", "devflow.weekly.capture.duration=P7D",
                "devflow.weekly.generation.start=00:00", "devflow.weekly.generation.duration=P7D",
                "devflow.attachments.local-root=" + configDir.resolve("attachments").toAbsolutePath().toString().replace("\\", "/")));
        java.nio.file.Files.write(configDir.resolve("application.properties"), standaloneProperties);
        var standaloneEnvironment = new java.util.HashMap<>(controlEnvironment);
        standaloneEnvironment.put("SPRING_CONFIG_LOCATION", configDir.toUri().toString());
        new WebApplicationContextRunner()
                .withUserConfiguration(DevFlowApplication.class)
                .withPropertyValues(resourceProperties.toArray(String[]::new))
                .withPropertyValues(
                        "spring.profiles.active=isolation-dev",
                        "server.address=127.0.0.1",
                        "spring.datasource.url=" + DB.getJdbcUrl(),
                        "spring.datasource.username=control_runtime",
                        "spring.datasource.password=" + PASSWORD,
                        "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
                        "devflow.data-isolation.mode=tenant-module",
                        "devflow.local-auth.enabled=true",
                        "yun.oidc.mode=off",
                        "devflow.authorization.mode=database",
                        "devflow.api.enabled=true",
                        "devflow.modules.ai-runtime.enabled=true",
                        "devflow.project.api.enabled=true",
                        "devflow.work-item.api.enabled=true",
                        "devflow.requirement.api.enabled=true",
                        "devflow.modules.requirement.enabled=true",
                        "devflow.modules.test-management.enabled=true",
                        "devflow.modules.time.enabled=true",
                        "devflow.modules.release.enabled=true",
                        "devflow.modules.capacity.enabled=true",
                        "devflow.modules.personal-workbench.enabled=true", "devflow.modules.design-artifact.enabled=true",
                        "devflow.modules.attachments.enabled=true", "devflow.modules.code-reference.enabled=true",
                        "devflow.modules.baseline.enabled=true", "devflow.modules.weekly.enabled=true",
                "devflow.weekly.zone=Asia/Shanghai", "devflow.weekly.capture.start=00:00", "devflow.weekly.capture.duration=P7D",
                "devflow.weekly.generation.start=00:00", "devflow.weekly.generation.duration=P7D",
                        "devflow.attachments.local-root=" + configDir.resolve("attachments").toAbsolutePath().toString().replace("\\", "/"))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(TenantModuleResourcePools.class);
                    assertThat(context).doesNotHaveBean(AiWorkflowController.class);
                    assertThat(context).doesNotHaveBean(com.yunect.devflow.ai.internal.JdbcAiRunStore.class);
                    assertThat(context.getBean(AssemblyStatus.class).modules()).doesNotContain("ai-runtime");
                    assertThat(context.getBean(AssemblyStatus.class).capabilities()).doesNotContain("ai-workflow");
                    var control = context.getBean(DataSource.class);
                    var jdbc = new JdbcTemplate(control);
                    var environment = controlEnvironment;
                    var firstAccountConsole = org.mockito.Mockito.mock(java.io.Console.class);
                    org.mockito.Mockito.when(firstAccountConsole.readLine("登录名: "))
                            .thenReturn("local-user");
                    char[] firstPassword = "temporary-password-123".toCharArray();
                    char[] firstConfirmation = "temporary-password-123".toCharArray();
                    org.mockito.Mockito.when(firstAccountConsole.readPassword("初始密码（至少12个字符，包含字母和数字）: "))
                            .thenReturn(firstPassword);
                    org.mockito.Mockito.when(firstAccountConsole.readPassword("再次输入初始密码: "))
                            .thenReturn(firstConfirmation);
                    LocalAccountBootstrapCommand.run(environment, firstAccountConsole);
                    for (char c : firstPassword) assertEquals('\0', c);
                    for (char c : firstConfirmation) assertEquals('\0', c);
                    var account = UUID.fromString(jdbc.queryForObject(
                            "SELECT id FROM local_accounts WHERE username='local-user'", String.class));
                    var firstTenantConsole = org.mockito.Mockito.mock(java.io.Console.class);
                    org.mockito.Mockito.when(firstTenantConsole.readLine("本地账号登录名: "))
                            .thenReturn("local-user");
                    org.mockito.Mockito.when(firstTenantConsole.readLine("租户标识（小写字母、数字、下划线或连字符）: "))
                            .thenReturn("team");
                    org.mockito.Mockito.when(firstTenantConsole.readLine("租户名称: "))
                            .thenReturn("Team");
                    char[] missingResourcePassword = "temporary-password-123".toCharArray();
                    char[] firstOwnerPassword = "temporary-password-123".toCharArray();
                    org.mockito.Mockito.when(firstTenantConsole.readPassword("本地账号密码: "))
                            .thenReturn(missingResourcePassword, firstOwnerPassword);
                    assertThrows(IllegalStateException.class, () -> LocalTenantBootstrapCommand.run(environment, firstTenantConsole));
                    for (char c : missingResourcePassword) assertEquals('\0', c);
                    assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM tenant_registry WHERE tenant_id='team'", Integer.class));
                    LocalTenantBootstrapCommand.run(standaloneEnvironment, firstTenantConsole);
                    for (char c : firstOwnerPassword) assertEquals('\0', c);
                    var accountConsole = org.mockito.Mockito.mock(java.io.Console.class);
                    org.mockito.Mockito.when(accountConsole.readLine("登录名: ")).thenReturn("user-b");
                    char[] accountPassword = "temporary-password-123".toCharArray(),
                            confirmation = "temporary-password-123".toCharArray();
                    org.mockito.Mockito.when(accountConsole.readPassword("初始密码（至少12个字符，包含字母和数字）: "))
                            .thenReturn(accountPassword);
                    org.mockito.Mockito.when(accountConsole.readPassword("再次输入初始密码: "))
                            .thenReturn(confirmation);
                    LocalAccountBootstrapCommand.runAdditional(environment, accountConsole);
                    for (char c : accountPassword) assertEquals('\0', c);
                    for (char c : confirmation) assertEquals('\0', c);
                    var accountB = UUID.fromString(
                            jdbc.queryForObject("SELECT id FROM local_accounts WHERE username='user-b'", String.class));
                    assertEquals(
                            0,
                            jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM tenant_memberships WHERE subject_id=?",
                                    Integer.class,
                                    accountB.toString()));
                    var console = org.mockito.Mockito.mock(java.io.Console.class);
                    org.mockito.Mockito.when(console.readLine("本地账号登录名: ")).thenReturn("user-b");
                    org.mockito.Mockito.when(console.readLine("租户标识（小写字母、数字、下划线或连字符）: "))
                            .thenReturn("team-b");
                    org.mockito.Mockito.when(console.readLine("租户名称: ")).thenReturn("Team B");
                    char[] ownerPassword = "temporary-password-123".toCharArray();
                    char[] wrongPassword = "incorrect-password-123".toCharArray();
                    org.mockito.Mockito.when(console.readPassword("本地账号密码: ")).thenReturn(wrongPassword, ownerPassword);
                    assertThrows(
                            IllegalArgumentException.class,
                            () -> LocalTenantBootstrapCommand.runAdditional(standaloneEnvironment, console));
                    for (char c : wrongPassword) assertEquals('\0', c);
                    assertEquals(
                            0,
                            jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM tenant_registry WHERE tenant_id='team-b'", Integer.class));
                    LocalTenantBootstrapCommand.runAdditional(standaloneEnvironment, console);
                    for (char c : ownerPassword) assertEquals('\0', c);
                    var routing = new TenantModuleCoreRoutingConfiguration();
                    var pools = context.getBean(TenantModuleResourcePools.class);
                    assertThat(routing.tenantModuleDataSources(pools, control, context.getEnvironment())).isNotNull();
                    var mvc = MockMvcBuilders.webAppContextSetup(context)
                            .apply(SecurityMockMvcConfigurers.springSecurity())
                            .build();
                    var login = mvc.perform(post("/api/local-auth/login")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"username\":\"local-user\",\"password\":\"temporary-password-123\"}"))
                            .andExpect(status().isOk())
                            .andReturn()
                            .getResponse()
                            .getContentAsString();
                    String token = com.jayway.jsonpath.JsonPath.read(login, "$.token");
                    var loginB = mvc.perform(post("/api/local-auth/login")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"username\":\"user-b\",\"password\":\"temporary-password-123\"}"))
                            .andExpect(status().isOk())
                            .andReturn()
                            .getResponse()
                            .getContentAsString();
                    String tokenB = com.jayway.jsonpath.JsonPath.read(loginB, "$.token");
                    mvc.perform(put("/api/v1/my/capacity/records?date=2026-12-10")
                                    .header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"requestId\":\"" + UUID.randomUUID()
                                            + "\",\"expectedVersion\":0,\"standardHours\":8,\"leaveHours\":0,\"overtimeHours\":0,\"note\":\"\"}"))
                            .andExpect(status().isOk());
                    mvc.perform(get("/api/v1/my/capacity/records?date=2026-12-10")
                                    .header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.record.standardHours").value(8));
                    mvc.perform(post("/api/v1/tenants/team/projects")
                                    .header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"projectId\":\"p\",\"name\":\"Project\"}"))
                            .andExpect(status().isOk());
                    var id = UUID.randomUUID();
                    String path = "/api/v1/tenants/team/projects/p/work-items";
                    mvc.perform(post(path)
                                    .header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"id\":\"" + id + "\",\"title\":\"Task\",\"type\":\"TASK\"}"))
                            .andExpect(status().isOk());
                    mvc.perform(post("/api/v1/tenants/team-b/projects")
                                    .header("Authorization", "Bearer " + tokenB)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"projectId\":\"p\",\"name\":\"Project B\"}"))
                            .andExpect(status().isOk());
                    String pathB = "/api/v1/tenants/team-b/projects/p/work-items";
                    var requirement = UUID.randomUUID();
                    var child = UUID.randomUUID();
                    String reqA = "/api/v1/tenants/team/projects/p/requirements",
                            reqB = "/api/v1/tenants/team-b/projects/p/requirements";
                    mvc.perform(post(reqA)
                                    .header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"id\":\"" + requirement
                                            + "\",\"title\":\"Requirement A\",\"description\":\"A\"}"))
                            .andExpect(status().isOk());
                    mvc.perform(post(reqB)
                                    .header("Authorization", "Bearer " + tokenB)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"id\":\"" + requirement
                                            + "\",\"title\":\"Requirement B\",\"description\":\"B\"}"))
                            .andExpect(status().isOk());
                    // Exercise the added modules through their restricted accounts in both tenant databases.
                    String rootA="/api/v1/tenants/team/projects/p", rootB="/api/v1/tenants/team-b/projects/p";
                    var baselineId=UUID.randomUUID(); var repositoryId=UUID.randomUUID();
                    for(var spec:List.of(new String[]{rootA,token,account.toString(),"20"},new String[]{rootB,tokenB,accountB.toString(),"30"})) {
                        mvc.perform(post(spec[0]+"/baseline").header("Authorization","Bearer "+spec[1]).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+baselineId+"\",\"initialPersonDays\":"+spec[3]+",\"approvalReference\":\"approval\",\"note\":\"pilot\"}")).andExpect(status().isOk());
                        mvc.perform(put(spec[0]+"/weekly-reports/policy").header("Authorization","Bearer "+spec[1]).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":0,\"required\":true,\"ownerIssuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"ownerSubject\":\""+spec[2]+"\",\"testMetricsEnabled\":false}")).andExpect(status().isOk());
                        mvc.perform(post(spec[0]+"/repositories").header("Authorization","Bearer "+spec[1]).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+repositoryId+"\",\"name\":\"GitLab\",\"url\":\"https://git.example/team/repo\"}")).andExpect(status().isOk());
                    }
                    var attachmentId=UUID.randomUUID();
                    var file=new org.springframework.mock.web.MockMultipartFile("file","note.txt","text/plain","attachment from tenant A".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    mvc.perform(multipart(rootA+"/work-item-attachments?id="+attachmentId+"&workItemId="+id).file(file).header("Authorization","Bearer "+token)).andExpect(status().isOk());
                    mvc.perform(get(rootA+"/work-item-attachments/"+attachmentId+"/download").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(content().string("attachment from tenant A"));
                    mvc.perform(get(rootA+"/work-item-attachments/"+attachmentId+"/download").header("Authorization","Bearer "+tokenB)).andExpect(status().isForbidden());
                    mvc.perform(get(rootA+"/baseline").header("Authorization","Bearer "+tokenB)).andExpect(status().isForbidden());
                    mvc.perform(get(rootA+"/weekly-reports/policy").header("Authorization","Bearer "+tokenB)).andExpect(status().isForbidden());
                    mvc.perform(get(rootA+"/repositories").header("Authorization","Bearer "+tokenB)).andExpect(status().isForbidden());
                    // The same review identifiers in two tenants must remain isolated even when modules share a tenant database.
                    var designId=UUID.randomUUID();var reviewId=UUID.randomUUID();
                    String designA="/api/v1/tenants/team/projects/p/design-artifacts",designB="/api/v1/tenants/team-b/projects/p/design-artifacts";
                    for(var spec:List.of(new String[]{designA,token,account.toString()},new String[]{designB,tokenB,accountB.toString()})){
                        mvc.perform(post(spec[0]).header("Authorization","Bearer "+spec[1]).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+designId+"\",\"requirementId\":\""+requirement+"\",\"requirementVersion\":1,\"title\":\"Design\",\"url\":\"https://example.com/design\",\"notes\":\"\"}")).andExpect(status().isOk());
                        mvc.perform(post(spec[0]+"/"+designId+"/reviews").header("Authorization","Bearer "+spec[1]).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+reviewId+"\",\"artifactVersion\":1,\"reviewerIssuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"reviewerSubject\":\""+spec[2]+"\"}")).andExpect(status().isOk());
                        mvc.perform(post(spec[0]+"/reviews/"+reviewId+"/conclusion").header("Authorization","Bearer "+spec[1]).contentType(MediaType.APPLICATION_JSON).content("{\"requestId\":\""+UUID.randomUUID()+"\",\"decision\":\"CHANGES_REQUESTED\",\"notes\":\"Check\"}")).andExpect(status().isOk());
                    }
                    String dispositionA=designA+"/reviews/mine/"+reviewId+"/disposition";
                    mvc.perform(post(dispositionA).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedRevision\":0,\"handled\":true}")).andExpect(status().isOk());
                    mvc.perform(post(dispositionA).header("Authorization","Bearer "+tokenB).contentType(MediaType.APPLICATION_JSON).content("{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedRevision\":1,\"handled\":false}")).andExpect(status().isForbidden());
                    mvc.perform(get("/api/v1/my/design-reviews/requested-results").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].disposition.handled").value(true));
                    mvc.perform(get("/api/v1/my/design-reviews/requested-results").header("Authorization","Bearer "+tokenB)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].disposition.handled").value(false));
                    // Both tenants may use the same version and review IDs, with separate follow-up state.
                    var releaseVersion=UUID.randomUUID();var releaseReview=UUID.randomUUID();
                    String releaseA="/api/v1/tenants/team/projects/p",releaseB="/api/v1/tenants/team-b/projects/p";
                    for(var spec:List.of(new String[]{releaseA,token,account.toString()},new String[]{releaseB,tokenB,accountB.toString()})){
                        mvc.perform(post(spec[0]+"/versions").header("Authorization","Bearer "+spec[1]).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+releaseVersion+"\",\"name\":\"Release\"}")).andExpect(status().isOk());
                        mvc.perform(post(spec[0]+"/versions/"+releaseVersion+"/review-assignments").header("Authorization","Bearer "+spec[1]).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+releaseReview+"\",\"versionRevision\":1,\"reviewerIssuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"reviewerSubject\":\""+spec[2]+"\"}")).andExpect(status().isOk());
                        mvc.perform(post(spec[0]+"/review-assignments/"+releaseReview+"/response").header("Authorization","Bearer "+spec[1]).contentType(MediaType.APPLICATION_JSON).content("{\"requestId\":\""+UUID.randomUUID()+"\",\"outcome\":\"APPROVED\",\"rationale\":\"Checked\"}")).andExpect(status().isOk());
                    }
                    String releaseDisposition=releaseA+"/review-assignments/mine/"+releaseReview+"/disposition";
                    mvc.perform(post(releaseDisposition).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedRevision\":0,\"handled\":true}")).andExpect(status().isOk());
                    mvc.perform(post(releaseDisposition).header("Authorization","Bearer "+tokenB).contentType(MediaType.APPLICATION_JSON).content("{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedRevision\":1,\"handled\":false}")).andExpect(status().isForbidden());
                    mvc.perform(get("/api/v1/my/release-reviews/requested-results").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].disposition.handled").value(true));
                    mvc.perform(get("/api/v1/my/release-reviews/requested-results").header("Authorization","Bearer "+tokenB)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].disposition.handled").value(false));
                    mvc.perform(post(reqA + "/" + requirement + "/manual-tasks")
                                    .header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"requirementVersion\":1,\"tasks\":[{\"id\":\"" + child
                                            + "\",\"title\":\"Implement A\"}]}"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.result[0].outcome").value("LINKED"));
                    mvc.perform(get(path + "/" + child + "/requirement-link")
                                    .header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.link.requirementId").value(requirement.toString()));
                    var caseId = UUID.randomUUID();
                    var execution = UUID.randomUUID();
                    String cases = "/api/v1/tenants/team/projects/p/test-cases";
                    mvc.perform(post(cases)
                                    .header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"id\":\"" + caseId
                                            + "\",\"title\":\"Acceptance\",\"steps\":\"verify\",\"expected\":\"pass\",\"requirementId\":\""
                                            + requirement + "\",\"requirementVersion\":1}"))
                            .andExpect(status().isOk());
                    mvc.perform(post(cases + "/" + caseId + "/executions")
                                    .header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"id\":\"" + execution
                                            + "\",\"caseVersion\":1,\"result\":\"PASS\",\"notes\":\"verified\"}"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.result").value("PASS"));
                    mvc.perform(get(reqA + "/" + requirement + "/test-cases")
                                    .header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.items[0].id").value(caseId.toString()));
                    String casesB = "/api/v1/tenants/team-b/projects/p/test-cases";
                    mvc.perform(post(casesB)
                                    .header("Authorization", "Bearer " + tokenB)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"id\":\"" + caseId
                                            + "\",\"title\":\"Acceptance B\",\"steps\":\"verify\",\"expected\":\"pass\",\"requirementId\":\""
                                            + requirement + "\",\"requirementVersion\":1}"))
                            .andExpect(status().isOk());
                    mvc.perform(get(reqB + "/" + requirement + "/test-cases")
                                    .header("Authorization", "Bearer " + tokenB))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.items[0].title").value("Acceptance B"));
                    // A second local user acts as a tester in tenant A without inheriting manager rights.
                    mvc.perform(post("/api/v1/tenants/team/local-members/existing")
                                    .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"username\":\"user-b\"}"))
                            .andExpect(status().isCreated());
                    String membershipPermissions = "/api/v1/tenants/team/projects/p/members/permissions";
                    String testerIdentity = "\"issuer\":\"" + LocalSecurityConfiguration.LOCAL_ISSUER
                            + "\",\"subject\":\"" + accountB + "\"";
                    mvc.perform(put(membershipPermissions).header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{" + testerIdentity + ",\"permissions\":[\"VIEW\",\"EXECUTE_TESTS\",\"VERIFY_DEFECT\",\"CREATE_WORK_ITEM\",\"UPDATE_WORK_ITEM\"],\"expectedRevision\":0}"))
                            .andExpect(status().isOk());
                    var developerResponse = mvc.perform(post("/api/v1/tenants/team/local-members").header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"username\":\"developer-c\",\"password\":\"temporary-password-123\"}"))
                            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
                    String developer = com.jayway.jsonpath.JsonPath.read(developerResponse, "$.id");
                    String developerIdentity = "\"issuer\":\"" + LocalSecurityConfiguration.LOCAL_ISSUER + "\",\"subject\":\"" + developer + "\"";
                    mvc.perform(put(membershipPermissions).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                                    .content("{" + developerIdentity + ",\"permissions\":[\"VIEW\",\"UPDATE_WORK_ITEM\"],\"expectedRevision\":0}"))
                            .andExpect(status().isOk());
                    var developerLogin = mvc.perform(post("/api/local-auth/login").contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"username\":\"developer-c\",\"password\":\"temporary-password-123\"}"))
                            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
                    String developerToken = com.jayway.jsonpath.JsonPath.read(developerLogin, "$.token");
                    mvc.perform(put(membershipPermissions).header("Authorization", "Bearer " + developerToken).contentType(MediaType.APPLICATION_JSON)
                                    .content("{" + developerIdentity + ",\"permissions\":[\"VIEW\",\"MANAGE_PROJECT\"],\"expectedRevision\":1}"))
                            .andExpect(status().isForbidden());
                    mvc.perform(get(cases + "/" + caseId).header("Authorization", "Bearer " + tokenB))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.title").value("Acceptance"));
                    var testerExecution = UUID.randomUUID();
                    mvc.perform(post(cases + "/" + caseId + "/executions").header("Authorization", "Bearer " + tokenB)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"id\":\"" + testerExecution + "\",\"caseVersion\":1,\"result\":\"PASS\",\"notes\":\"tester verified\"}"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.result").value("PASS"));
                    mvc.perform(post(cases).header("Authorization", "Bearer " + tokenB).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"id\":\"" + UUID.randomUUID() + "\",\"title\":\"unauthorized case\",\"steps\":\"x\",\"expected\":\"y\"}"))
                            .andExpect(status().isForbidden());
                    // A tester reports a failure, the developer fixes it, and the tester verifies twice.
                    var failure = UUID.randomUUID();
                    var defect = UUID.randomUUID();
                    String defectPath = path + "/" + defect;
                    mvc.perform(post(cases + "/" + caseId + "/executions").header("Authorization", "Bearer " + tokenB)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"id\":\"" + failure + "\",\"caseVersion\":1,\"result\":\"FAIL\",\"notes\":\"reproduced\"}"))
                            .andExpect(status().isOk());
                    mvc.perform(get(cases + "/executions/project-page").param("result", "FAIL").header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.items[?(@.id == '" + failure + "')].actorIssuer").value(org.hamcrest.Matchers.hasItem(LocalSecurityConfiguration.LOCAL_ISSUER)))
                            .andExpect(jsonPath("$.result.items[?(@.id == '" + failure + "')].actorSubject").value(org.hamcrest.Matchers.hasItem(accountB.toString())));
                    mvc.perform(post(path).header("Authorization", "Bearer " + tokenB).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"id\":\"" + defect + "\",\"title\":\"Acceptance defect\",\"type\":\"DEFECT\"}"))
                            .andExpect(status().isOk());
                    mvc.perform(put(defectPath + "/severity").header("Authorization", "Bearer " + tokenB).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"expectedRevision\":0,\"requestId\":\"" + UUID.randomUUID() + "\",\"severity\":\"MAJOR\"}"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.severity").value("MAJOR"));
                    mvc.perform(get(path + "/summary/defect-severity").header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result[?(@.severity == 'MAJOR')].open").value(org.hamcrest.Matchers.hasItem(1)));
                    mvc.perform(get(path + "/planned-page").param("severity","MAJOR").header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].item.id.value").value(defect.toString()))
                            .andExpect(jsonPath("$.result.items[0].severity").value("MAJOR"));
                    mvc.perform(get(path + "/export.csv").param("severity","MAJOR").header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("Acceptance defect")))
                            .andExpect(content().string(org.hamcrest.Matchers.containsString("严重程度")));
                    mvc.perform(put(defectPath + "/details").header("Authorization", "Bearer " + tokenB).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"expectedVersion\":1,\"description\":\"test failure\",\"reproduction\":\"verify\",\"expected\":\"pass\",\"actual\":\"failure\"}"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(2));
                    mvc.perform(post(cases + "/" + caseId + "/executions/" + failure + "/defects")
                                    .header("Authorization", "Bearer " + tokenB).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"requestId\":\"" + UUID.randomUUID() + "\",\"defectId\":\"" + defect + "\"}"))
                            .andExpect(status().isOk());
                    mvc.perform(get(defectPath + "/test-executions").header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].executionId").value(failure.toString()))
                            .andExpect(jsonPath("$.result.items[0].result").value("FAIL"));
                    mvc.perform(put(defectPath + "/assignee").header("Authorization", "Bearer " + developerToken).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"expectedVersion\":2," + developerIdentity + "}"))
                            .andExpect(status().isOk());
                    mvc.perform(get("/api/v1/my/work-items").param("tenant","team").param("project","p").param("keyword","Acceptance defect").header("Authorization","Bearer "+developerToken))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].item.id.value").value(defect.toString()))
                            .andExpect(jsonPath("$.result.items[0].severity").value("MAJOR")).andExpect(jsonPath("$.result.items[0].severityAvailable").value(true));
                    var viewId=UUID.randomUUID();var viewRequest=UUID.randomUUID();
                    String severityView="{\"expectedRevision\":0,\"requestId\":\""+viewRequest+"\",\"view\":{\"id\":\""+viewId+"\",\"name\":\"严重缺陷\",\"filters\":{\"status\":\"unfinished\",\"tenant\":\"team\",\"project\":\"p\",\"type\":\"DEFECT\",\"priority\":\"ALL\",\"deadline\":\"all\",\"sort\":\"original\",\"keyword\":\"\",\"severity\":\"MAJOR\"}}}";
                    mvc.perform(put("/api/v1/my/work-item-views").header("Authorization","Bearer "+developerToken).contentType(MediaType.APPLICATION_JSON).content(severityView)).andExpect(status().isOk());
                    mvc.perform(put("/api/v1/my/work-item-views").header("Authorization","Bearer "+developerToken).contentType(MediaType.APPLICATION_JSON).content(severityView)).andExpect(status().isOk());
                    mvc.perform(get("/api/v1/my/work-item-views").header("Authorization","Bearer "+developerToken)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].filters.severity").value("MAJOR"));
                    mvc.perform(patch(defectPath + "/status").header("Authorization", "Bearer " + developerToken).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"expectedVersion\":3,\"status\":\"IN_PROGRESS\"}"))
                            .andExpect(status().isOk());
                    String reviewer = "\"reviewerIssuer\":\"" + LocalSecurityConfiguration.LOCAL_ISSUER + "\",\"reviewerSubject\":\"" + accountB + "\"";
                    mvc.perform(post(defectPath + "/submit-verification").header("Authorization", "Bearer " + developerToken).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"expectedVersion\":4," + reviewer + "}"))
                            .andExpect(status().isOk());
                    mvc.perform(post(defectPath + "/verification").header("Authorization", "Bearer " + developerToken).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"expectedVersion\":5,\"result\":\"PASS\",\"notes\":\"unauthorized\"}"))
                            .andExpect(status().isForbidden());
                    mvc.perform(post(defectPath + "/verification").header("Authorization", "Bearer " + tokenB).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"expectedVersion\":5,\"result\":\"FAIL\",\"notes\":\"still failing\"}"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.assigneeSubject").value(developer));
                    mvc.perform(post(defectPath + "/submit-verification").header("Authorization", "Bearer " + developerToken).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"expectedVersion\":6," + reviewer + "}"))
                            .andExpect(status().isOk());
                    mvc.perform(post(defectPath + "/verification").header("Authorization", "Bearer " + tokenB).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"expectedVersion\":7,\"result\":\"PASS\",\"notes\":\"verified\"}"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("DONE"));
                    mvc.perform(get(defectPath + "/verification").header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(2));
                    mvc.perform(get(pathB + "/" + defect).header("Authorization", "Bearer " + tokenB))
                            .andExpect(status().isBadRequest());
                    assertEquals(0, new JdbcTemplate(migrationB).queryForObject(
                            "SELECT COUNT(*) FROM work_items WHERE id=?", Integer.class, defect.toString()));
                    var testerKeyResponse = mvc.perform(post("/api/local-auth/api-keys").header("Authorization", "Bearer " + tokenB)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"name\":\"tester-reader\",\"scopes\":[\"test-cases:read\"],\"validDays\":7}"))
                            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
                    String testerKey = com.jayway.jsonpath.JsonPath.read(testerKeyResponse, "$.secret");
                    String testerOpenCase = "/api/open/v1/tenants/team/projects/p/test-cases/" + caseId;
                    mvc.perform(get(testerOpenCase).header("X-API-Key", testerKey)).andExpect(status().isOk());
                    mvc.perform(put(membershipPermissions).header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{" + testerIdentity + ",\"permissions\":[],\"expectedRevision\":1}"))
                            .andExpect(status().isOk());
                    mvc.perform(get(testerOpenCase).header("X-API-Key", testerKey)).andExpect(status().isForbidden());
                    mvc.perform(get("/api/open/v1/tenants/team-b/projects/p/test-cases/" + caseId).header("X-API-Key", testerKey))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.title").value("Acceptance B"));
                    mvc.perform(post(cases + "/" + caseId + "/executions").header("Authorization", "Bearer " + tokenB)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"id\":\"" + UUID.randomUUID() + "\",\"caseVersion\":1,\"result\":\"PASS\",\"notes\":\"revoked\"}"))
                            .andExpect(status().isForbidden());
                    // Open API routes the same case UUID to the authenticated tenant and enforces key scope.
                    var keyResponse = mvc.perform(post("/api/local-auth/api-keys")
                                    .header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"name\":\"case-reader\",\"scopes\":[\"test-cases:read\"],\"validDays\":7}"))
                            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
                    String caseKey = com.jayway.jsonpath.JsonPath.read(keyResponse, "$.secret");
                    String caseKeyId = com.jayway.jsonpath.JsonPath.read(keyResponse, "$.id");
                    String openCases = "/api/open/v1/tenants/team/projects/p/test-cases";
                    mvc.perform(get(openCases + "/" + caseId).header("X-API-Key", caseKey))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.title").value("Acceptance"))
                            .andExpect(jsonPath("$.result.code").value("CASE-00001"));
                    mvc.perform(get(openCases + "/search").param("q", "1").header("X-API-Key", caseKey))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(caseId.toString()));
                    mvc.perform(get("/api/open/v1/tenants/team-b/projects/p/test-cases/" + caseId).header("X-API-Key", caseKey))
                            .andExpect(status().isForbidden());
                    mvc.perform(get("/api/open/v1/tenants/team/projects/p/requirements/" + requirement).header("X-API-Key", caseKey))
                            .andExpect(status().isForbidden());
                    mvc.perform(delete("/api/local-auth/api-keys/" + caseKeyId).header("Authorization", "Bearer " + token))
                            .andExpect(status().isNoContent());
                    mvc.perform(get(openCases + "/" + caseId).header("X-API-Key", caseKey))
                            .andExpect(status().isUnauthorized());
                    mvc.perform(get(cases + "/" + caseId + "/executions").header("Authorization", "Bearer " + tokenB))
                            .andExpect(status().isForbidden());
                    // Link an existing case without altering a test plan pinned to its earlier version.
                    var existingCase = UUID.randomUUID();
                    var plan = UUID.randomUUID();
                    mvc.perform(post(cases).header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"id\":\"" + existingCase + "\",\"title\":\"Existing case\",\"steps\":\"original steps\",\"expected\":\"original result\"}"))
                            .andExpect(status().isOk());
                    mvc.perform(post(cases + "/plans").header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"id\":\"" + plan + "\",\"title\":\"Regression\"}"))
                            .andExpect(status().isOk());
                    mvc.perform(post(cases + "/plans/" + plan + "/cases").header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"caseId\":\"" + existingCase + "\",\"caseVersion\":1,\"expectedVersion\":1}"))
                            .andExpect(status().isOk());
                    String linkBody = "{\"expectedVersion\":1,\"title\":\"Existing case\",\"steps\":\"original steps\",\"expected\":\"original result\",\"requirementId\":\"" + requirement + "\",\"requirementVersion\":1}";
                    mvc.perform(put(cases + "/" + existingCase).header("Authorization", "Bearer " + tokenB)
                                    .contentType(MediaType.APPLICATION_JSON).content(linkBody))
                            .andExpect(status().isForbidden());
                    mvc.perform(put(cases + "/" + existingCase).header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON).content(linkBody))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.version").value(2))
                            .andExpect(jsonPath("$.result.requirementId").value(requirement.toString()));
                    mvc.perform(get(cases + "/" + existingCase + "/versions/1").header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.requirementId").doesNotExist())
                            .andExpect(jsonPath("$.result.steps").value("original steps"));
                    mvc.perform(get(cases + "/plans/" + plan + "/cases").header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result[0].caseVersion").value(1));
                    mvc.perform(put(cases + "/" + existingCase).header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON).content(linkBody))
                            .andExpect(status().isConflict());
                    mvc.perform(get(reqA + "/" + requirement + "/test-cases/summary?version=1")
                                    .header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.currentVersion").value(2));
                    var version = UUID.randomUUID();
                    String versions = "/api/v1/tenants/team/projects/p/versions";
                    mvc.perform(post(versions)
                                    .header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"id\":\"" + version
                                            + "\",\"name\":\"v1\",\"plannedDate\":\"2026-12-31\"}"))
                            .andExpect(status().isOk());
                    var releaseDefect=UUID.randomUUID();
                    mvc.perform(post(path+"/with-details").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"id\":\""+releaseDefect+"\",\"title\":\"Release risk\",\"severity\":\"CRITICAL\"}"))
                            .andExpect(status().isOk());
                    mvc.perform(put(path+"/"+releaseDefect+"/target-version").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"expectedItemRevision\":1,\"expectedLinkRevision\":0,\"requestId\":\""+UUID.randomUUID()+"\",\"targetId\":\""+version+"\",\"targetRevision\":1}"))
                            .andExpect(status().isOk());
                    mvc.perform(get(path+"/by-target-version/"+version).header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[?(@.id == '"+releaseDefect+"')].severity").value(org.hamcrest.Matchers.hasItem("CRITICAL")));
                    mvc.perform(get(path+"/by-target-version/"+version).header("Authorization", "Bearer " + tokenB)).andExpect(status().isForbidden());
                    mvc.perform(put(reqA + "/" + requirement + "/target-version")
                                    .header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"requestId\":\"" + UUID.randomUUID()
                                            + "\",\"expectedRequirementRevision\":1,\"expectedLinkRevision\":0,\"targetId\":\""
                                            + version + "\",\"targetRevision\":1}"))
                            .andExpect(status().isOk());
                    mvc.perform(get(reqA + "/by-target-version/" + version).header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].title").value("Requirement A"));
                    mvc.perform(get(reqA + "/lifecycle/batch").param("ids", requirement.toString()).header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result." + requirement + ".requirementVersion").value(1));
                    mvc.perform(get(reqA + "/lifecycle/batch").param("ids", requirement.toString()).header("Authorization", "Bearer " + tokenB))
                            .andExpect(status().isForbidden());
                    mvc.perform(
                                    post(versions + "/" + version + "/reviews")
                                            .header("Authorization", "Bearer " + token)
                                            .contentType(MediaType.APPLICATION_JSON)
                                            .content(
                                                    "{\"requestId\":\"" + UUID.randomUUID()
                                                            + "\",\"versionRevision\":1,\"outcome\":\"APPROVED\",\"rationale\":\"test passed\",\"evidence\":\"verified execution\"}"))
                            .andExpect(status().isOk());
                    String time = "/api/v1/tenants/team/projects/p/time-entries";
                    var entry = UUID.randomUUID();
                    mvc.perform(
                                    post(time)
                                            .header("Authorization", "Bearer " + token)
                                            .contentType(MediaType.APPLICATION_JSON)
                                            .content(
                                                    "{\"id\":\"" + entry + "\",\"workItemId\":\"" + child
                                                            + "\",\"workDate\":\"2026-12-03\",\"hours\":2,\"activity\":\"development\",\"description\":\"implementation\"}"))
                            .andExpect(status().isOk());
                    mvc.perform(get(time).header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.result[0].id").value(entry.toString()));
                    mvc.perform(get(time).header("Authorization", "Bearer " + tokenB))
                            .andExpect(status().isForbidden());
                    mvc.perform(post(versions + "/" + version + "/transition")
                                    .header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"requestId\":\"" + UUID.randomUUID()
                                            + "\",\"expectedRevision\":1,\"target\":\"RELEASED\"}"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.status").value("RELEASED"));
                    mvc.perform(get(reqB + "/" + requirement).header("Authorization", "Bearer " + token))
                            .andExpect(status().isForbidden());
                    mvc.perform(get(reqA + "/" + requirement).header("Authorization", "Bearer " + tokenB))
                            .andExpect(status().isForbidden());
                    mvc.perform(get(path + "/" + child).header("Authorization", "Bearer " + tokenB))
                            .andExpect(status().isForbidden());
                    mvc.perform(get(pathB + "/" + child).header("Authorization", "Bearer " + tokenB))
                            .andExpect(status().isBadRequest());
                    mvc.perform(post(pathB)
                                    .header("Authorization", "Bearer " + tokenB)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"id\":\"" + id + "\",\"title\":\"Task B\",\"type\":\"TASK\"}"))
                            .andExpect(status().isOk());
                    // The same identifiers in distinct tenants must retain independent values.
                    var customField = UUID.randomUUID();
                    String fieldsA = "/api/v1/tenants/team/projects/p/work-item-custom-fields";
                    String fieldsB = "/api/v1/tenants/team-b/projects/p/work-item-custom-fields";
                    for (var spec : List.of(new String[]{fieldsA, token, "Field A"}, new String[]{fieldsB, tokenB, "Field B"})) {
                        mvc.perform(post(spec[0]).header("Authorization", "Bearer " + spec[1]).contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"id\":\"" + customField + "\",\"name\":\"" + spec[2] + "\",\"type\":\"TEXT\"}"))
                                .andExpect(status().isOk());
                    }
                    String customA = path + "/" + id + "/custom-fields/" + customField;
                    String customB = pathB + "/" + id + "/custom-fields/" + customField;
                    for (var spec : List.of(new String[]{customA, token, "Value A"}, new String[]{customB, tokenB, "Value B"})) {
                        mvc.perform(put(spec[0]).header("Authorization", "Bearer " + spec[1]).contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"requestId\":\"" + UUID.randomUUID() + "\",\"expectedRevision\":0,\"fieldRevision\":1,\"value\":\"" + spec[2] + "\"}"))
                                .andExpect(status().isOk());
                    }
                    mvc.perform(get(path + "/" + id + "/custom-fields").header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result[0].value").value("Value A"));
                    mvc.perform(get(pathB + "/" + id + "/custom-fields").header("Authorization", "Bearer " + tokenB))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result[0].value").value("Value B"));
                    mvc.perform(get(customA + "/history").header("Authorization", "Bearer " + tokenB)).andExpect(status().isForbidden());
                    // Selection options, filtering and export stay in the tenant's work-item resource.
                    var choiceField = UUID.randomUUID();
                    for (var spec : List.of(new String[]{fieldsA, token, "Client A"}, new String[]{fieldsB, tokenB, "Client B"})) {
                        mvc.perform(post(spec[0]).header("Authorization", "Bearer " + spec[1]).contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"id\":\"" + choiceField + "\",\"name\":\"Customer\",\"type\":\"SELECT\",\"options\":[\"" + spec[2] + "\"]}"))
                                .andExpect(status().isOk());
                    }
                    for (var spec : List.of(new String[]{path, token, "Client A"}, new String[]{pathB, tokenB, "Client B"})) {
                        mvc.perform(put(spec[0] + "/" + id + "/custom-fields/" + choiceField).header("Authorization", "Bearer " + spec[1]).contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"requestId\":\"" + UUID.randomUUID() + "\",\"expectedRevision\":0,\"fieldRevision\":1,\"value\":\"" + spec[2] + "\"}"))
                                .andExpect(status().isOk());
                        mvc.perform(get(spec[0] + "/planned-page").header("Authorization", "Bearer " + spec[1]).param("customFieldId",choiceField.toString()).param("customFieldValue",spec[2]))
                                .andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1));
                        mvc.perform(get(spec[0] + "/export.csv").header("Authorization", "Bearer " + spec[1]).param("customFieldId",choiceField.toString()).param("customFieldValue",spec[2]).param("exportField",choiceField.toString()))
                                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(spec[2])));
                    }
                    mvc.perform(get(pathB + "/planned-page").header("Authorization", "Bearer " + tokenB).param("customFieldId",choiceField.toString()).param("customFieldValue","Client A"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    // Equal numeric values must match despite formatting, without crossing tenants sharing identifiers.
                    var numberField = UUID.randomUUID();
                    for (var spec : List.of(new String[]{fieldsA, path, token, "1.0000"}, new String[]{fieldsB, pathB, tokenB, "2.0000"})) {
                        mvc.perform(post(spec[0]).header("Authorization", "Bearer " + spec[2]).contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"id\":\"" + numberField + "\",\"name\":\"Estimate\",\"type\":\"NUMBER\"}"))
                                .andExpect(status().isOk());
                        mvc.perform(put(spec[1] + "/" + id + "/custom-fields/" + numberField).header("Authorization", "Bearer " + spec[2]).contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"requestId\":\"" + UUID.randomUUID() + "\",\"expectedRevision\":0,\"fieldRevision\":1,\"value\":\"" + spec[3] + "\"}"))
                                .andExpect(status().isOk());
                    }
                    mvc.perform(get(path + "/planned-page").header("Authorization", "Bearer " + token).param("customFieldId",numberField.toString()).param("customFieldValue","01.0"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1));
                    mvc.perform(get(pathB + "/planned-page").header("Authorization", "Bearer " + tokenB).param("customFieldId",numberField.toString()).param("customFieldValue","01.0"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get(pathB + "/export.csv").header("Authorization", "Bearer " + tokenB).param("customFieldId",numberField.toString()).param("customFieldValue","2.0").param("exportField",numberField.toString()))
                            .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("2.0000"))).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("1.0000"))));
                    mvc.perform(get(path + "/planned-page").header("Authorization", "Bearer " + tokenB).param("customFieldId",numberField.toString()).param("customFieldValue","1"))
                            .andExpect(status().isForbidden());
                    // The same item and field are filled in tenant A but cleared in tenant B.
                    mvc.perform(put(pathB + "/" + id + "/custom-fields/" + numberField).header("Authorization", "Bearer " + tokenB).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"requestId\":\"" + UUID.randomUUID() + "\",\"expectedRevision\":1,\"fieldRevision\":1,\"value\":null}"))
                            .andExpect(status().isOk());
                    mvc.perform(get(pathB + "/planned-page").header("Authorization", "Bearer " + tokenB).param("customFieldId",numberField.toString()).param("customFieldEmpty","true"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[*].item.id.value", org.hamcrest.Matchers.hasItem(id.toString())));
                    mvc.perform(get(path + "/planned-page").header("Authorization", "Bearer " + token).param("customFieldId",numberField.toString()).param("customFieldEmpty","true"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[*].item.id.value", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem(id.toString()))));
                    mvc.perform(get(pathB + "/export.csv").header("Authorization", "Bearer " + tokenB).param("customFieldId",numberField.toString()).param("customFieldEmpty","true"))
                            .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(id.toString())));
                    mvc.perform(get(path + "/export.csv").header("Authorization", "Bearer " + tokenB).param("customFieldId",numberField.toString()).param("customFieldEmpty","true"))
                            .andExpect(status().isForbidden());
                    mvc.perform(get(fieldsA + "/" + choiceField + "/history").header("Authorization", "Bearer " + tokenB)).andExpect(status().isForbidden());
                    mvc.perform(get(pathB + "/" + id).header("Authorization", "Bearer " + token))
                            .andExpect(status().isForbidden());
                    mvc.perform(get(path + "/" + id).header("Authorization", "Bearer " + tokenB))
                            .andExpect(status().isForbidden());
                    mvc.perform(get(pathB + "/" + id).header("Authorization", "Bearer " + tokenB))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.title").value("Task B"))
                            .andExpect(jsonPath("$.result.status").value("TODO"));
                    mvc.perform(put(path + "/" + id + "/assignee")
                                    .header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"expectedVersion\":1,\"issuer\":\""
                                            + LocalSecurityConfiguration.LOCAL_ISSUER + "\",\"subject\":\"" + account
                                            + "\"}"))
                            .andExpect(status().isOk());
                    mvc.perform(patch(path + "/" + id + "/status")
                                    .header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"expectedVersion\":2,\"status\":\"IN_PROGRESS\"}"))
                            .andExpect(status().isOk());
                    String blockedBody="{\"expectedVersion\":3,\"status\":\"BLOCKED\",\"reason\":\"waiting for interface\",\"requestId\":\""+UUID.randomUUID()+"\"}";
                    mvc.perform(patch(path + "/" + id + "/status").header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON).content(blockedBody))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("BLOCKED"));
                    mvc.perform(patch(path + "/" + id + "/status").header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON).content(blockedBody))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(4));
                    mvc.perform(get("/api/v1/my/work-items").header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.items[?(@.item.id.value == '"+id+"')].blockReason").value(org.hamcrest.Matchers.hasItem("waiting for interface")));
                    mvc.perform(get(path + "/" + id + "/history").header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.result[?(@.to == 'BLOCKED')].reason").value(org.hamcrest.Matchers.contains("waiting for interface")));
                    String resumedBody="{\"expectedVersion\":4,\"status\":\"IN_PROGRESS\",\"reason\":\"interface ready\",\"requestId\":\""+UUID.randomUUID()+"\"}";
                    mvc.perform(patch(path + "/" + id + "/status").header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON).content(resumedBody))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(5));
                    mvc.perform(get(path + "/" + id + "/history").header("Authorization", "Bearer " + tokenB)).andExpect(status().isForbidden());
                    mvc.perform(patch(path + "/" + id + "/status")
                                    .header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"expectedVersion\":5,\"status\":\"DONE\"}"))
                            .andExpect(status().isOk());
                    mvc.perform(get(path + "/" + id).header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.status").value("DONE"));
                    mvc.perform(get(pathB + "/" + id).header("Authorization", "Bearer " + tokenB))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.title").value("Task B"))
                            .andExpect(jsonPath("$.result.status").value("TODO"));
                    // The same person can belong to two tenants. Same UUIDs must not collapse their work items.
                    var lookupA="/api/v1/tenants/team/local-members/lookup";
                    var lookupB="/api/v1/tenants/team-b/local-members/lookup";
                    mvc.perform(get(lookupA).param("username","developer-c").header("Authorization","Bearer "+token))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].status").value("ACTIVE"));
                    mvc.perform(get(lookupB).param("username","developer-c").header("Authorization","Bearer "+tokenB))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
                    mvc.perform(get(lookupB).param("username","developer-c").header("Authorization","Bearer "+token))
                            .andExpect(status().isForbidden());
                    mvc.perform(post("/api/v1/tenants/team-b/local-members/existing")
                                    .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"username\":\"local-user\"}"))
                            .andExpect(status().isForbidden());
                    mvc.perform(post("/api/v1/tenants/team-b/local-members/existing")
                                    .header("Authorization", "Bearer " + tokenB).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"username\":\"local-user\"}"))
                            .andExpect(status().isCreated());
                    mvc.perform(post("/api/v1/tenants/team-b/local-members/existing")
                                    .header("Authorization", "Bearer " + tokenB).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"username\":\"local-user\"}"))
                            .andExpect(status().isBadRequest());
                    mvc.perform(post("/api/v1/tenants/team-b/local-members/existing")
                                    .header("Authorization", "Bearer " + tokenB).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"username\":\"missing-user\"}"))
                            .andExpect(status().isBadRequest());
                    mvc.perform(get(pathB + "/" + id).header("Authorization", "Bearer " + token))
                            .andExpect(status().isForbidden());
                    mvc.perform(put("/api/v1/tenants/team-b/projects/p/members/permissions")
                                    .header("Authorization", "Bearer " + tokenB).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"issuer\":\"" + LocalSecurityConfiguration.LOCAL_ISSUER + "\",\"subject\":\"" + account
                                            + "\",\"permissions\":[\"VIEW\"],\"expectedRevision\":0}"))
                            .andExpect(status().isOk());
                    mvc.perform(put(pathB + "/" + id + "/assignee").header("Authorization", "Bearer " + tokenB)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"expectedVersion\":1,\"issuer\":\"" + LocalSecurityConfiguration.LOCAL_ISSUER
                                            + "\",\"subject\":\"" + account + "\"}"))
                            .andExpect(status().isOk());
                    var preferences = "/api/v1/my/workbench/preferences";
                    mvc.perform(put(preferences).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"expectedRevision\":0,\"requestId\":\"" + UUID.randomUUID() + "\",\"preset\":\"developer\",\"order\":[\"work-items\"],\"hidden\":[]}"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.preset").value("developer"));
                    mvc.perform(get(preferences).header("Authorization", "Bearer " + tokenB))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.preset").value("default"));
                    String defer = "/api/v1/my/deferred-work-items/team/p/" + id;
                    mvc.perform(put(defer).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"deferred\":true,\"requestId\":\"" + UUID.randomUUID() + "\"}"))
                            .andExpect(status().isOk());
                    mvc.perform(get("/api/v1/my/work-items").header("Authorization", "Bearer " + token))
                            .andDo(result -> { if (result.getResponse().getStatus() >= 500) throw new AssertionError("personal portfolio failed", result.getResolvedException()); })
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.items.length()").value(2))
                            .andExpect(jsonPath("$.result.items[*].item.title").value(org.hamcrest.Matchers.containsInAnyOrder("Task", "Task B")))
                            .andExpect(jsonPath("$.result.incomplete").value(false))
                            .andExpect(jsonPath("$.result.items[?(@.item.title == 'Task')].deferred").value(org.hamcrest.Matchers.hasItem(true)))
                            .andExpect(jsonPath("$.result.items[?(@.item.title == 'Task B')].deferred").value(org.hamcrest.Matchers.hasItem(false)));
                    // A second visible project with no assignments exercises the batched
                    // project hint against real tenant-isolated module accounts.
                    mvc.perform(post("/api/v1/tenants/team/projects").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"projectId\":\"empty-portfolio\",\"name\":\"Empty portfolio\"}"))
                            .andExpect(status().isOk());
                    mvc.perform(post("/api/v1/tenants/team/projects").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"projectId\":\"empty-portfolio-2\",\"name\":\"Empty portfolio 2\"}"))
                            .andExpect(status().isOk());
                    try(var audit=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var sql=audit.createStatement()) {
                        sql.execute("SET GLOBAL general_log = OFF");sql.execute("SET GLOBAL log_output = 'TABLE'");sql.execute("TRUNCATE TABLE mysql.general_log");sql.execute("SET GLOBAL general_log = ON");
                        try{
                            mvc.perform(get("/api/v1/my/work-items/batches").header("Authorization","Bearer "+token))
                                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[*].item.title").value(org.hamcrest.Matchers.hasItems("Task","Task B")));
                        }finally{sql.execute("SET GLOBAL general_log = OFF");}
                        try(var rows=sql.executeQuery("SELECT COUNT(*) FROM mysql.general_log WHERE command_type='Query' AND argument LIKE 'SELECT DISTINCT project_id FROM work_items WHERE BINARY tenant_id%' AND argument LIKE '%empty-portfolio%' AND user_host LIKE 'shared_work%'")){assertTrue(rows.next());assertTrue(rows.getLong(1)>0,"tenant work account must execute batched project hint");}
                        try(var rows=sql.executeQuery("SELECT COUNT(*) FROM mysql.general_log WHERE command_type='Query' AND argument LIKE 'SELECT project_id FROM project_grants WHERE BINARY tenant_id%' AND argument LIKE '%empty-portfolio%' AND user_host LIKE 'shared_project%'")){assertTrue(rows.next());assertTrue(rows.getLong(1)>0,"tenant project account must authorize candidates in a batch");}
                        try(var rows=sql.executeQuery("SELECT COUNT(*) FROM mysql.general_log WHERE command_type='Query' AND argument LIKE 'SELECT project_id FROM project_catalog WHERE BINARY tenant_id%' AND argument LIKE '%empty-portfolio%' AND argument LIKE '%empty-portfolio-2%' AND user_host LIKE 'shared_project%'")){assertTrue(rows.next());assertTrue(rows.getLong(1)>0,"tenant project account must recheck skipped projects in a batch");}
                        try(var rows=sql.executeQuery("SELECT COUNT(*) FROM mysql.general_log WHERE command_type='Query' AND argument LIKE 'SELECT w.id,w.title,w.status,w.version%' AND argument LIKE '%empty-portfolio%' AND user_host LIKE 'shared_work%'")){assertTrue(rows.next());assertEquals(0,rows.getLong(1),"empty project must not execute personal item page query");}
                    }
                    mvc.perform(get("/api/v1/my/work-items/batches").param("cursor","invalid!").header("Authorization","Bearer "+token))
                            .andExpect(status().isBadRequest());
                    String portfolioValidation="{\"projects\":[{\"tenant\":\"team\",\"project\":\"p\"},{\"tenant\":\"team-b\",\"project\":\"p\"}]}";
                    mvc.perform(post("/api/v1/my/search/batches/validate").header("Authorization","Bearer "+tokenB).contentType(MediaType.APPLICATION_JSON).content(portfolioValidation))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.denied.length()").value(1)).andExpect(jsonPath("$.result.denied[0].tenant").value("team"));
                    mvc.perform(post("/api/v1/my/search/batches/validate").contentType(MediaType.APPLICATION_JSON).content(portfolioValidation)).andExpect(status().isUnauthorized());
                    mvc.perform(post("/api/v1/my/work-items/batches/validate").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(portfolioValidation))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.denied.length()").value(0));
                    mvc.perform(get("/api/v1/my/work-items").param("tenant","team-b").param("project","p").param("keyword","Task B").header("Authorization","Bearer "+token))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1))
                            .andExpect(jsonPath("$.result.items[0].item.title").value("Task B"))
                            .andExpect(jsonPath("$.result.items[0].project.project.tenantId.value").value("team-b"));
                    mvc.perform(get("/api/v1/my/search").param("tenant","team-b").param("project","p").param("kind","WORK_ITEM").param("keyword","Task B").param("mine","true").header("Authorization","Bearer "+token))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.groups[0].items[0].title").value("Task B"));
                    mvc.perform(get("/api/v1/my/search").param("tenant","team-b").param("project","p").param("kind","WORK_ITEM").param("keyword","Task B").param("mine","true").header("Authorization","Bearer "+tokenB))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.groups.length()").value(0));
                    mvc.perform(get("/api/v1/my/search/project").param("tenant","team-b").param("project","p").param("kind","WORK_ITEM").param("keyword","Task B").param("mine","true").header("Authorization","Bearer "+token))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].title").value("Task B"));
                    mvc.perform(get("/api/v1/my/work-items").param("tenant","team").param("project","p").param("keyword","Task B").header("Authorization","Bearer "+token))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get("/api/v1/my/work-items").param("tenant","team").param("project","p").param("keyword","Task").header("Authorization","Bearer "+tokenB))
                            .andExpect(status().isForbidden());
                    mvc.perform(put("/api/v1/my/work-item-order").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"expectedRevision\":0,\"requestId\":\"" + UUID.randomUUID() + "\",\"items\":[{\"tenant\":\"team-b\",\"project\":\"p\",\"id\":\"" + id + "\"},{\"tenant\":\"team\",\"project\":\"p\",\"id\":\"" + id + "\"}]}"))
                            .andExpect(status().isOk());
                    mvc.perform(get("/api/v1/my/work-items").header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.items[?(@.item.title == 'Task B')].manualRank").value(org.hamcrest.Matchers.hasItem(0)));
                    mvc.perform(post("/api/v1/tenants/team-b/local-members/" + account + "/suspend")
                                    .header("Authorization", "Bearer " + tokenB))
                            .andExpect(status().isNoContent());
                    mvc.perform(get(lookupB).param("username","local-user").header("Authorization","Bearer "+tokenB))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].status").value("SUSPENDED"));
                    mvc.perform(get(lookupA).param("username","local-user").header("Authorization","Bearer "+token))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].status").value("ACTIVE"));
                    mvc.perform(get("/api/v1/my/work-items").header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1))
                            .andExpect(jsonPath("$.result.items[0].item.title").value("Task"));
                    mvc.perform(get("/api/v1/my/work-items").param("tenant","team-b").param("project","p").param("keyword","Task B").header("Authorization","Bearer "+token))
                            .andExpect(status().isForbidden());
                    mvc.perform(post("/api/v1/my/work-items/batches/validate").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(portfolioValidation))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.denied.length()").value(1)).andExpect(jsonPath("$.result.denied[0].tenant").value("team-b"));
                    jdbc.update(
                            "UPDATE tenant_memberships SET status='SUSPENDED' WHERE tenant_id='team-b' AND subject_id=?",
                            accountB.toString());
                    mvc.perform(get(pathB + "/" + id).header("Authorization", "Bearer " + tokenB))
                            .andExpect(status().isForbidden());
                    mvc.perform(get(path + "/" + id).header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.status").value("DONE"));
                    try (var c = project.getConnection();
                            var sql = c.createStatement()) {
                        assertThrows(SQLException.class, () -> sql.executeQuery("SELECT * FROM work_items"));
                    }
                    try (var c = work.getConnection();
                            var sql = c.createStatement()) {
                        assertThrows(SQLException.class, () -> sql.executeQuery("SELECT * FROM project_grants"));
                        assertThrows(SQLException.class, () -> sql.executeQuery("SELECT * FROM requirement_heads"));
                        assertThrows(
                                SQLException.class, () -> sql.executeQuery("SELECT * FROM shared_web_b.work_items"));
                    }
                    try (var c = source("shared_web", "shared_test").getConnection();
                            var sql = c.createStatement()) {
                        assertThrows(SQLException.class, () -> sql.executeQuery("SELECT * FROM work_items"));
                        assertThrows(
                                SQLException.class,
                                () -> sql.executeQuery("SELECT * FROM shared_web_b.test_case_heads"));
                    }
                    try (var c = source("shared_web", "shared_time").getConnection();
                            var sql = c.createStatement()) {
                        assertThrows(SQLException.class, () -> sql.executeQuery("SELECT * FROM work_items"));
                    }
                    // A tester can report a useful defect without permission to edit existing work items.
                    var reporterResponse=mvc.perform(post("/api/v1/tenants/team/local-members").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"reporter-d\",\"password\":\"temporary-password-123\"}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
                    String reporter=com.jayway.jsonpath.JsonPath.read(reporterResponse,"$.id");
                    mvc.perform(put(membershipPermissions).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"issuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"subject\":\""+reporter+"\",\"permissions\":[\"VIEW\",\"CREATE_WORK_ITEM\",\"EXECUTE_TESTS\"],\"expectedRevision\":0}")).andExpect(status().isOk());
                    var reporterLogin=mvc.perform(post("/api/local-auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"reporter-d\",\"password\":\"temporary-password-123\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
                    String reporterToken=com.jayway.jsonpath.JsonPath.read(reporterLogin,"$.token");var reported=UUID.randomUUID();
                    String reportBody="{\"id\":\""+reported+"\",\"title\":\"登录失败\",\"type\":\"DEFECT\",\"severity\":\"MAJOR\",\"reproduction\":\"打开登录页\",\"expected\":\"进入系统\",\"actual\":\"无响应\"}";
                    mvc.perform(post(path+"/with-details").header("Authorization","Bearer "+reporterToken).contentType(MediaType.APPLICATION_JSON).content(reportBody)).andExpect(status().isOk());
                    mvc.perform(get(path+"/"+reported+"/severity").header("Authorization","Bearer "+reporterToken)).andExpect(status().isOk()).andExpect(jsonPath("$.result.severity").value("MAJOR"));
                    mvc.perform(post(path+"/with-details").header("Authorization","Bearer "+reporterToken).contentType(MediaType.APPLICATION_JSON).content(reportBody.replace("MAJOR","MINOR"))).andExpect(status().isConflict());
                    var plannedDefect=UUID.randomUUID();String plannedBody="{\"id\":\""+plannedDefect+"\",\"title\":\"计划缺陷\",\"type\":\"DEFECT\",\"severity\":\"CRITICAL\",\"dueDate\":\"2026-12-20\"}";
                    mvc.perform(post(path+"/with-initial-plan").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(plannedBody)).andExpect(status().isOk());
                    mvc.perform(post(path+"/with-initial-plan").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(plannedBody)).andExpect(status().isOk());
                    mvc.perform(get(path+"/"+plannedDefect+"/severity").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.severity").value("CRITICAL"));
                    mvc.perform(post(path+"/with-details").header("Authorization","Bearer "+reporterToken).contentType(MediaType.APPLICATION_JSON).content(reportBody)).andExpect(status().isOk());
                    mvc.perform(get(path+"/"+reported+"/details").header("Authorization","Bearer "+reporterToken)).andExpect(status().isOk()).andExpect(jsonPath("$.result.details.reproduction").value("打开登录页"));
                    mvc.perform(put(path+"/"+reported+"/details").header("Authorization","Bearer "+reporterToken).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":1,\"actual\":\"覆盖\"}")).andExpect(status().isForbidden());
                    mvc.perform(post(cases+"/"+caseId+"/executions/"+failure+"/defects").header("Authorization","Bearer "+reporterToken).contentType(MediaType.APPLICATION_JSON).content("{\"requestId\":\""+UUID.randomUUID()+"\",\"defectId\":\""+reported+"\"}")).andExpect(status().isOk());
                    mvc.perform(get("/api/v1/tenants/team-b/projects/p/work-items/"+reported+"/details").header("Authorization","Bearer "+tokenB)).andExpect(status().is4xxClientError());
                    new JdbcTemplate(migrationB).update("UPDATE flyway_project_schema_history SET checksum=checksum+1 WHERE version='9'");
                    var missing = assertThrows(IllegalStateException.class,
                            () -> routing.tenantModuleDataSources(pools, control, context.getEnvironment()));
                    assertThat(missing.getMessage()).contains("team-b", "project");
                    new JdbcTemplate(migrationB).update("UPDATE flyway_project_schema_history SET checksum=checksum-1 WHERE version='9'");
                    if (Boolean.getBoolean("devflow.browser-defect-test")) {
                        mvc.perform(put(membershipPermissions).header("Authorization", "Bearer " + token)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{" + testerIdentity + ",\"permissions\":[\"VIEW\",\"EXECUTE_TESTS\",\"VERIFY_DEFECT\",\"CREATE_WORK_ITEM\",\"UPDATE_WORK_ITEM\"],\"expectedRevision\":2}"))
                                .andExpect(status().isOk());
                    }
                });
        var launch = new ArrayList<String>();
        standaloneProperties.forEach(property -> launch.add("--" + property));
        launch.addAll(List.of("--spring.profiles.active=isolation-dev", "--server.address=127.0.0.1", "--server.port=0",
                "--spring.main.banner-mode=off", "--spring.datasource.url=" + DB.getJdbcUrl(),
                "--spring.datasource.username=control_runtime", "--spring.datasource.password=" + PASSWORD,
                "--spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver", "--devflow.local-auth.enabled=true",
                "--yun.oidc.mode=off", "--devflow.authorization.mode=database", "--devflow.api.enabled=true",
                "--devflow.modules.ai-runtime.enabled=true", "--devflow.requirement.api.enabled=true",
                "--devflow.backup.inventory-path=" + configDir.resolve("inventory.json").toAbsolutePath()));
        try (var app = new org.springframework.boot.builder.SpringApplicationBuilder(DevFlowApplication.class)
                .run(launch.toArray(String[]::new))) {
            int port = app.getEnvironment().getRequiredProperty("local.server.port", Integer.class);
            var client = java.net.http.HttpClient.newHttpClient();
            var origin = "http://127.0.0.1:" + port;
            var anonymous = client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin + "/api/v1/tenants/team/projects")).GET().build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(401, anonymous.statusCode());
            var login = client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin + "/api/local-auth/login"))
                    .header("Content-Type", "application/json").POST(java.net.http.HttpRequest.BodyPublishers.ofString(
                            "{\"username\":\"local-user\",\"password\":\"temporary-password-123\"}")).build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(200, login.statusCode());
            String token = com.jayway.jsonpath.JsonPath.read(login.body(), "$.token");
            var create = client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin + "/api/v1/tenants/team/projects"))
                    .header("Authorization", "Bearer " + token).header("Content-Type", "application/json")
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"projectId\":\"http-project\",\"name\":\"HTTP Project\"}")).build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(200, create.statusCode());
            var list = client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin + "/api/v1/tenants/team/projects"))
                    .header("Authorization", "Bearer " + token).GET().build(), java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(200, list.statusCode());
            assertTrue(list.body().contains("http-project"));
            var denied = client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin + "/api/v1/tenants/team-b/projects"))
                    .header("Authorization", "Bearer " + token).GET().build(), java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(403, denied.statusCode());
            if (Boolean.getBoolean("devflow.shared-restore-test")) BackupResourceInventory.run(app.getEnvironment());
            if (Boolean.getBoolean("devflow.browser-core-test") || Boolean.getBoolean("devflow.browser-requirement-test") || Boolean.getBoolean("devflow.browser-defect-test") || Boolean.getBoolean("devflow.browser-block-test")) {
                var directory = java.nio.file.Path.of(Objects.requireNonNull(System.getenv("DEVFLOW_BROWSER_CORE_DIR"))).toRealPath();
                java.nio.file.Files.writeString(directory.resolve("ready"), Integer.toString(port), java.nio.file.StandardOpenOption.CREATE_NEW);
                var timeout = System.nanoTime() + java.time.Duration.ofMinutes(10).toNanos();
                while (!java.nio.file.Files.exists(directory.resolve("done")) && System.nanoTime() < timeout) Thread.sleep(200);
                assertTrue(java.nio.file.Files.exists(directory.resolve("done")), "browser validation did not finish");
                if (Boolean.getBoolean("devflow.browser-block-test")) {
                    assertEquals(1, new JdbcTemplate(migration).queryForObject("SELECT COUNT(*) FROM work_items w JOIN work_item_history h ON h.item_id=w.id AND h.tenant_id=w.tenant_id AND h.project_id=w.project_id WHERE w.tenant_id='team' AND w.project_id='p' AND w.title='浏览器阻塞任务' AND w.status='BLOCKED' AND h.new_status='BLOCKED' AND h.reason='等待联调接口'",Integer.class));
                    assertEquals(0, new JdbcTemplate(migrationB).queryForObject("SELECT COUNT(*) FROM work_items WHERE title='浏览器阻塞任务'",Integer.class));
                }
                if (Boolean.getBoolean("devflow.browser-core-test")) {
                    assertEquals(1, new JdbcTemplate(migration).queryForObject(
                            "SELECT COUNT(*) FROM work_items WHERE tenant_id='team' AND project_id='p' AND title='浏览器闭环任务'", Integer.class));
                    assertEquals(0, new JdbcTemplate(migrationB).queryForObject(
                            "SELECT COUNT(*) FROM work_items WHERE title='浏览器闭环任务'", Integer.class));
                }
                if (Boolean.getBoolean("devflow.browser-requirement-test")) {
                    var own = new JdbcTemplate(migration);
                    assertEquals(1, own.queryForObject("SELECT COUNT(*) FROM test_case_heads h JOIN test_case_versions v ON v.case_id=h.id AND v.version=h.current_version WHERE h.tenant_id='team' AND h.project_id='p' AND h.current_version=2 AND v.title='浏览器用例' AND v.requirement_id IS NOT NULL AND v.requirement_version=1", Integer.class));
                    assertEquals(1, own.queryForObject("SELECT COUNT(*) FROM test_case_versions WHERE title='浏览器用例' AND version=1 AND requirement_id IS NULL", Integer.class));
                    assertEquals(0, new JdbcTemplate(migrationB).queryForObject("SELECT COUNT(*) FROM test_case_versions WHERE title='浏览器用例'", Integer.class));
                }
                if (Boolean.getBoolean("devflow.browser-defect-test")) {
                    assertEquals(1, new JdbcTemplate(migration).queryForObject(
                            "SELECT COUNT(*) FROM work_items WHERE tenant_id='team' AND project_id='p' AND title='浏览器失败缺陷' AND creator_subject=(SELECT id FROM sharedcontrol.local_accounts WHERE username='user-b')", Integer.class));
                    assertEquals(0, new JdbcTemplate(migrationB).queryForObject(
                            "SELECT COUNT(*) FROM work_items WHERE title='浏览器失败缺陷'", Integer.class));
                }
            }
        }
        if (Boolean.getBoolean("devflow.shared-restore-test")) verifySharedRestore(configDir, moduleTables, controlTables, standaloneProperties);
        if (Boolean.getBoolean("devflow.isolated-jar-test")) verifyPackagedApplication(configDir);
    }

    private void verifySharedRestore(java.nio.file.Path dir, Map<String,Set<String>> modules, Set<String> controlTables, List<String> applicationProperties) throws Exception {
        if (Boolean.getBoolean("devflow.cross-server-restore-test")) {
            try (var destination=new MySQLContainer("mysql:8.4.13").withDatabaseName("targetcontrol").withUsername("targetcontrol").withPassword(PASSWORD)) {
                destination.start();
                verifySharedRestore(dir,modules,controlTables,applicationProperties,destination);
            }
        } else verifySharedRestore(dir,modules,controlTables,applicationProperties,DB);
    }

    private void verifySharedRestore(java.nio.file.Path dir, Map<String,Set<String>> modules, Set<String> controlTables, List<String> applicationProperties, MySQLContainer destination) throws Exception {
        var mapper = tools.jackson.databind.json.JsonMapper.shared();
        var inventoryPath = dir.resolve("inventory.json");
        var inventory = mapper.readTree(java.nio.file.Files.readAllBytes(inventoryPath));
        var databases = inventory.get("databases");
        assertEquals(3, databases.size(), "one control and one database per tenant");
        var targets = new ArrayList<Map<String,Object>>();
        var counts = new HashMap<String, Map<String,Integer>>();
        var content = new HashMap<String, Map<String,List<Map<String,Object>>>>();
        var queries = Map.of("work", "SELECT id, tenant_id, project_id, title FROM work_items ORDER BY id",
                "requirements", "SELECT requirement_id, version, title, description FROM requirement_versions ORDER BY requirement_id, version",
                "baseline", "SELECT id, tenant_id, project_id, initial_person_days, approval_reference, note FROM project_baselines ORDER BY id");
        var tables = List.of("work_items", "requirement_heads", "project_baselines", "work_item_attachment_reservations");
        for (var entry : databases) {
            String tenant = entry.get("tenant").isNull() ? null : entry.get("tenant").asString();
            String database = entry.get("database").asString();
            String target = tenant == null ? "restore_shared_control" : tenant.equals("team") ? "restore_shared_a" : "restore_shared_b";
            var row = new LinkedHashMap<String,Object>(); row.put("name",entry.get("name").asString()); row.put("database",target); row.put("tenant",tenant); targets.add(row);
            if (tenant != null) {
                var jdbc = new JdbcTemplate(source(database,"root")); var values = new HashMap<String,Integer>();
                for (var table : tables) values.put(table, jdbc.queryForObject("SELECT COUNT(*) FROM `"+table+"`",Integer.class));
                counts.put(target, values);
                var snapshots = new HashMap<String,List<Map<String,Object>>>();
                for (var query : queries.entrySet()) snapshots.put(query.getKey(),jdbc.queryForList(query.getValue()));
                content.put(target,snapshots);
            }
            try (var connection=DriverManager.getConnection(destination.getJdbcUrl(),"root",PASSWORD); var sql=connection.createStatement()) {
                sql.execute("CREATE DATABASE `"+target+"`");
                sql.execute("GRANT CREATE, CREATE ROUTINE, EVENT ON `"+target+"`.* TO 'root'@'localhost'");
            }
        }
        assertTrue(counts.get("restore_shared_a").get("work_items") > 0);
        assertTrue(counts.get("restore_shared_a").get("project_baselines") > 0);
        assertTrue(counts.get("restore_shared_a").get("work_item_attachment_reservations") > 0);
        var config = DB.execInContainer("sh","-c","umask 077; printf '[client]\\nuser=root\\npassword="+PASSWORD+"\\n' > /tmp/restore-shared.cnf");
        assertEquals(0,config.getExitCode());
        if (destination != DB) assertEquals(0,destination.execInContainer("sh","-c","umask 077; printf '[client]\\nuser=root\\npassword="+PASSWORD+"\\n' > /tmp/restore-shared.cnf").getExitCode());
        var targetMap=dir.resolve("target-map.json"); java.nio.file.Files.write(targetMap,mapper.writeValueAsBytes(targets));
        var output=dir.resolve("restored-attachments");java.nio.file.Files.createDirectory(output);
        var backup=dir.resolve("shared-restore-point");var attachments=dir.resolve("attachments");
        String python=System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win")?"python":"python3";
        var script=java.nio.file.Path.of("..","deploy","isolated_restore_point.py").toAbsolutePath();
        runRestoreCommand(dir,python,script.toString(),"backup",DB.getContainerId(),"/tmp/restore-shared.cnf",inventoryPath.toString(),attachments.toString(),backup.toString());
        runRestoreCommand(dir,python,script.toString(),"restore",destination.getContainerId(),"/tmp/restore-shared.cnf",targetMap.toString(),backup.toString(),output.toString());
        for (var target : counts.entrySet()) {
            var jdbc=new JdbcTemplate(new DriverManagerDataSource(destination.getJdbcUrl().replace("/"+destination.getDatabaseName(),"/"+target.getKey()),"root",PASSWORD));
            for (var table : target.getValue().entrySet()) assertEquals(table.getValue(),jdbc.queryForObject("SELECT COUNT(*) FROM `"+table.getKey()+"`",Integer.class));
            for (var query : queries.entrySet()) assertEquals(content.get(target.getKey()).get(query.getKey()),jdbc.queryForList(query.getValue()),target.getKey()+" "+query.getKey());
        }
        try (var files=java.nio.file.Files.walk(output)) {
            assertTrue(files.filter(java.nio.file.Files::isRegularFile).anyMatch(file -> {try{return java.util.Arrays.equals(java.nio.file.Files.readAllBytes(file),"attachment from tenant A".getBytes(java.nio.charset.StandardCharsets.UTF_8));}catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}}));
        }
        // Restore data does not restore database grants; provision the same restricted access separately.
        try (var connection=DriverManager.getConnection(destination.getJdbcUrl(),"root",PASSWORD);var sql=connection.createStatement()) {
            if (destination != DB) {
                sql.execute("CREATE USER 'control_runtime'@'%' IDENTIFIED BY '"+PASSWORD+"'");
                for (var tenant:List.of("a","b")) for (var module:modules.keySet()) {
                    String user=module+(tenant.equals("b")?"_b":"");
                    sql.execute("CREATE USER '"+user+"'@'%' IDENTIFIED BY '"+PASSWORD+"'");
                }
            }
            for (var table:controlTables) sql.execute("GRANT "+(table.startsWith("flyway_")?"SELECT":"SELECT,INSERT,UPDATE,DELETE")+" ON restore_shared_control.`"+table+"` TO 'control_runtime'@'%'");
            for (var tenant:List.of("a","b")) for (var module:modules.entrySet()) for (var table:module.getValue()) {
                String user=module.getKey()+(tenant.equals("b")?"_b":"");
                sql.execute("GRANT "+(table.startsWith("flyway_")?"SELECT":"SELECT,INSERT,UPDATE,DELETE")+" ON restore_shared_"+tenant+".`"+table+"` TO '"+user+"'@'%'");
            }
        }
        var launch = new ArrayList<String>();
        for (var property:applicationProperties) {
            if (property.startsWith("devflow.attachments.local-root=")) continue;
            launch.add("--"+property.replace(DB.getJdbcUrl().replace("/sharedcontrol","/shared_web_b"),destination.getJdbcUrl().replace("/"+destination.getDatabaseName(),"/restore_shared_b"))
                    .replace(DB.getJdbcUrl().replace("/sharedcontrol","/shared_web"),destination.getJdbcUrl().replace("/"+destination.getDatabaseName(),"/restore_shared_a")));
        }
        launch.addAll(List.of("--spring.profiles.active=isolation-dev", "--server.address=127.0.0.1", "--server.port=0",
                "--spring.main.banner-mode=off", "--spring.datasource.url="+destination.getJdbcUrl().replace("/"+destination.getDatabaseName(),"/restore_shared_control"),
                "--spring.datasource.username=control_runtime", "--spring.datasource.password="+PASSWORD,
                "--spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver", "--devflow.local-auth.enabled=true",
                "--yun.oidc.mode=off", "--devflow.authorization.mode=database", "--devflow.api.enabled=true",
                "--devflow.requirement.api.enabled=true", "--devflow.attachments.local-root="+output.toAbsolutePath()));
        try (var app=new org.springframework.boot.builder.SpringApplicationBuilder(DevFlowApplication.class).run(launch.toArray(String[]::new))) {
            int port=app.getEnvironment().getRequiredProperty("local.server.port",Integer.class);
            verifyRestoredHttp(port,destination);
        }
        if (Boolean.getBoolean("devflow.packaged-restore-test")) verifyRestoredPackage(dir,launch,destination);
    }

    private void verifyRestoredHttp(int port, MySQLContainer destination) throws Exception {
        var client=java.net.http.HttpClient.newHttpClient();String origin="http://127.0.0.1:"+port;
        var login=client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin+"/api/local-auth/login"))
                .header("Content-Type","application/json").POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"username\":\"local-user\",\"password\":\"temporary-password-123\"}")).build(),java.net.http.HttpResponse.BodyHandlers.ofString());
        assertEquals(200,login.statusCode(),login.body());String token=com.jayway.jsonpath.JsonPath.read(login.body(),"$.token");
        String root="/api/v1/tenants/team/projects/p";
        for (var check:Map.of(root+"/work-items","Task",root+"/requirements","Requirement A",root+"/baseline","approval").entrySet()) {
            var response=client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin+check.getKey())).header("Authorization","Bearer "+token).GET().build(),java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(200,response.statusCode(),response.body());assertTrue(response.body().contains(check.getValue()),response.body());
        }
        String attachmentId=new JdbcTemplate(new DriverManagerDataSource(destination.getJdbcUrl().replace("/"+destination.getDatabaseName(),"/restore_shared_a"),"root",PASSWORD)).queryForObject("SELECT id FROM work_item_attachment_reservations LIMIT 1",String.class);
        var download=client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin+root+"/work-item-attachments/"+attachmentId+"/download")).header("Authorization","Bearer "+token).GET().build(),java.net.http.HttpResponse.BodyHandlers.ofString());
        assertEquals(200,download.statusCode());assertEquals("attachment from tenant A",download.body());
        var denied=client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin+"/api/v1/tenants/team-b/projects/p/baseline")).header("Authorization","Bearer "+token).GET().build(),java.net.http.HttpResponse.BodyHandlers.ofString());
        assertEquals(403,denied.statusCode());
    }

    private void verifyRestoredPackage(java.nio.file.Path dir,List<String> launch,MySQLContainer destination) throws Exception {
        var jar=java.nio.file.Path.of("target","devflow-app-1.0.0-SNAPSHOT.jar").toAbsolutePath();
        assertTrue(java.nio.file.Files.isRegularFile(jar),"build the packaged JAR before this test");
        int port;try(var socket=new java.net.ServerSocket(0,0,java.net.InetAddress.getByName("127.0.0.1"))){port=socket.getLocalPort();}
        var properties=dir.resolve("restored-application.properties");
        var lines=new ArrayList<String>();for(var option:launch) if(!option.startsWith("--server.port="))lines.add(option.substring(2).replace("\\","/"));
        lines.add("server.port="+port);java.nio.file.Files.write(properties,lines);
        var executable=java.nio.file.Path.of(System.getProperty("java.home"),"bin","java").toString();
        var builder=new ProcessBuilder(executable,"-jar",jar.toString());builder.redirectErrorStream(true).redirectOutput(dir.resolve("restored-package.log").toFile());
        builder.environment().put("SPRING_CONFIG_LOCATION",properties.toUri().toString());var process=builder.start();
        try {
            var client=java.net.http.HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(2)).build();
            var deadline=System.nanoTime()+java.time.Duration.ofSeconds(120).toNanos();boolean ready=false;
            while(process.isAlive() && System.nanoTime()<deadline){try{client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:"+port+"/api/local-auth/login")).timeout(java.time.Duration.ofSeconds(2)).GET().build(),java.net.http.HttpResponse.BodyHandlers.discarding());ready=true;break;}catch(java.io.IOException ignored){Thread.sleep(250);}}
            assertTrue(ready,"restored packaged application failed to start: "+java.nio.file.Files.readString(dir.resolve("restored-package.log")));
            verifyRestoredHttp(port,destination);
        } finally {process.destroy();if(!process.waitFor(10,java.util.concurrent.TimeUnit.SECONDS)){process.destroyForcibly();process.waitFor();}}
    }

    private static void runRestoreCommand(java.nio.file.Path dir,String... args) throws Exception {
        var log=dir.resolve("shared-restore.log");var builder=new ProcessBuilder(args).redirectErrorStream(true).redirectOutput(log.toFile());builder.environment().put("PYTHONIOENCODING","utf-8");
        var process=builder.start();try { assertTrue(process.waitFor(180,java.util.concurrent.TimeUnit.SECONDS),"restore timed out");assertEquals(0,process.exitValue(),java.nio.file.Files.readString(log)); } finally { if(process.isAlive()){process.destroyForcibly();process.waitFor();} }
    }

    private void verifyPackagedApplication(java.nio.file.Path configDir) throws Exception {
        var jar = java.nio.file.Path.of("target", "devflow-app-1.0.0-SNAPSHOT.jar").toAbsolutePath();
        assertTrue(java.nio.file.Files.isRegularFile(jar), "build the packaged JAR before running this test");
        int port;
        try (var socket = new java.net.ServerSocket(0, 0, java.net.InetAddress.getByName("127.0.0.1"))) {
            port = socket.getLocalPort();
        }
        var executable = java.nio.file.Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var processBuilder = new ProcessBuilder(executable, "-jar", jar.toString());
        processBuilder.redirectErrorStream(true).redirectOutput(configDir.resolve("packaged-devflow.log").toFile());
        var env = processBuilder.environment();
        env.put("SPRING_CONFIG_LOCATION", configDir.toUri().toString());
        env.put("SPRING_PROFILES_ACTIVE", "isolation-dev");
        env.put("SERVER_ADDRESS", "127.0.0.1");
        env.put("SERVER_PORT", Integer.toString(port));
        env.put("SPRING_DATASOURCE_URL", DB.getJdbcUrl());
        env.put("SPRING_DATASOURCE_USERNAME", "control_runtime");
        env.put("SPRING_DATASOURCE_PASSWORD", PASSWORD);
        env.put("SPRING_DATASOURCE_DRIVER_CLASS_NAME", "com.mysql.cj.jdbc.Driver");
        env.put("DEVFLOW_LOCAL_AUTH_ENABLED", "true");
        env.put("YUN_OIDC_MODE", "off");
        env.put("DEVFLOW_AUTHORIZATION_MODE", "database");
        env.put("DEVFLOW_API_ENABLED", "true");
        env.put("DEVFLOW_MODULES_AI_RUNTIME_ENABLED", "true");
        env.put("DEVFLOW_REQUIREMENT_API_ENABLED", "true");
        var process = processBuilder.start();
        try {
            var client = java.net.http.HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(2)).build();
            var origin = java.net.URI.create("http://127.0.0.1:" + port);
            var deadline = System.nanoTime() + java.time.Duration.ofSeconds(120).toNanos();
            boolean ready = false;
            while (process.isAlive() && System.nanoTime() < deadline) {
                try {
                    client.send(java.net.http.HttpRequest.newBuilder(origin.resolve("/api/local-auth/login"))
                            .timeout(java.time.Duration.ofSeconds(2)).GET().build(), java.net.http.HttpResponse.BodyHandlers.discarding());
                    ready = true;
                    break;
                } catch (java.io.IOException ignored) { Thread.sleep(250); }
            }
            assertTrue(ready, "packaged DevFlow failed to start; inspect packaged-devflow.log in the test directory");
            var login = client.send(java.net.http.HttpRequest.newBuilder(origin.resolve("/api/local-auth/login"))
                    .header("Content-Type", "application/json").POST(java.net.http.HttpRequest.BodyPublishers.ofString(
                            "{\"username\":\"local-user\",\"password\":\"temporary-password-123\"}")).build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(200, login.statusCode());
            String token = com.jayway.jsonpath.JsonPath.read(login.body(), "$.token");
            var me = client.send(java.net.http.HttpRequest.newBuilder(origin.resolve("/api/local-auth/me"))
                    .header("Authorization", "Bearer " + token).GET().build(), java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(200, me.statusCode());
            String subject = com.jayway.jsonpath.JsonPath.read(me.body(), "$.subject");
            var create = client.send(java.net.http.HttpRequest.newBuilder(origin.resolve("/api/v1/tenants/team/projects"))
                    .header("Authorization", "Bearer " + token).header("Content-Type", "application/json")
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"projectId\":\"jar-project\",\"name\":\"JAR Project\"}")).build(),
                    java.net.http.HttpResponse.BodyHandlers.discarding());
            assertEquals(200, create.statusCode());
            var list = client.send(java.net.http.HttpRequest.newBuilder(origin.resolve("/api/v1/tenants/team/projects"))
                    .header("Authorization", "Bearer " + token).GET().build(), java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(200, list.statusCode());
            assertTrue(list.body().contains("jar-project"));
            var requirement = UUID.randomUUID();
            var task = UUID.randomUUID();
            var caseId = UUID.randomUUID();
            var execution = UUID.randomUUID();
            var version = UUID.randomUUID();
            String base = "/api/v1/tenants/team/projects/jar-project";
            var created = postJson(client, origin, token, base + "/requirements",
                    "{\"id\":\"" + requirement + "\",\"title\":\"JAR requirement\",\"description\":\"acceptance\"}");
            assertEquals(200, created.statusCode());
            var decomposition = postJson(client, origin, token, base + "/requirements/" + requirement + "/manual-tasks",
                    "{\"requirementVersion\":1,\"tasks\":[{\"id\":\"" + task + "\",\"title\":\"Implement\"}]}");
            assertEquals(200, decomposition.statusCode());
            assertEquals("LINKED", com.jayway.jsonpath.JsonPath.read(decomposition.body(), "$.result[0].outcome"));
            var taskDetails = client.send(java.net.http.HttpRequest.newBuilder(origin.resolve(base + "/work-items/" + task))
                    .header("Authorization", "Bearer " + token).GET().build(), java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(200, taskDetails.statusCode());
            var packagedField=UUID.randomUUID();
            var packagedCreate=postJson(client,origin,token,base+"/work-item-custom-fields","{\"id\":\""+packagedField+"\",\"name\":\"Source\",\"type\":\"SELECT\",\"options\":[\"Internal\",\"Client\"]}");
            assertEquals(200,packagedCreate.statusCode(),packagedCreate.body());
            var packagedValue=sendJson(client,origin,token,"PUT",base+"/work-items/"+task+"/custom-fields/"+packagedField,"{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedRevision\":0,\"fieldRevision\":1,\"value\":\"Client\"}");
            assertEquals(200,packagedValue.statusCode(),packagedValue.body());
            var packagedExport=client.send(java.net.http.HttpRequest.newBuilder(origin.resolve(base+"/work-items/export.csv?customFieldId="+packagedField+"&customFieldValue=Client&exportField="+packagedField)).header("Authorization","Bearer "+token).GET().build(),java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(200,packagedExport.statusCode(),packagedExport.body());assertTrue(packagedExport.body().contains("Client"));assertTrue(packagedExport.body().contains(task.toString()));
            long taskVersion = ((Number) com.jayway.jsonpath.JsonPath.read(taskDetails.body(), "$.result.version")).longValue();
            var assignment = sendJson(client, origin, token, "PUT", base + "/work-items/" + task + "/assignee",
                    "{\"expectedVersion\":" + taskVersion + ",\"issuer\":\"https://devflow.local.invalid\",\"subject\":\"" + subject + "\"}");
            assertEquals(200, assignment.statusCode());
            taskVersion = ((Number) com.jayway.jsonpath.JsonPath.read(assignment.body(), "$.result.version")).longValue();
            var started = sendJson(client, origin, token, "PATCH", base + "/work-items/" + task + "/status",
                    "{\"expectedVersion\":" + taskVersion + ",\"status\":\"IN_PROGRESS\"}");
            assertEquals(200, started.statusCode());
            taskVersion = ((Number) com.jayway.jsonpath.JsonPath.read(started.body(), "$.result.version")).longValue();
            var complete = sendJson(client, origin, token, "PATCH", base + "/work-items/" + task + "/status",
                    "{\"expectedVersion\":" + taskVersion + ",\"status\":\"DONE\"}");
            assertEquals(200, complete.statusCode());
            assertEquals("DONE", com.jayway.jsonpath.JsonPath.read(complete.body(), "$.result.status"));
            var newCase = postJson(client, origin, token, base + "/test-cases",
                    "{\"id\":\"" + caseId + "\",\"title\":\"Acceptance\",\"steps\":\"verify\",\"expected\":\"pass\",\"requirementId\":\"" + requirement + "\",\"requirementVersion\":1}");
            assertEquals(200, newCase.statusCode());
            var result = postJson(client, origin, token, base + "/test-cases/" + caseId + "/executions",
                    "{\"id\":\"" + execution + "\",\"caseVersion\":1,\"result\":\"PASS\",\"notes\":\"verified\"}");
            assertEquals(200, result.statusCode());
            assertEquals("PASS", com.jayway.jsonpath.JsonPath.read(result.body(), "$.result.result"));
            var time = postJson(client, origin, token, base + "/time-entries",
                    "{\"id\":\"" + UUID.randomUUID() + "\",\"workItemId\":\"" + task + "\",\"workDate\":\"2026-12-03\",\"hours\":2,\"activity\":\"development\",\"description\":\"implementation\"}");
            assertEquals(200, time.statusCode());
            assertEquals(200, postJson(client, origin, token, base + "/versions",
                    "{\"id\":\"" + version + "\",\"name\":\"v1\",\"plannedDate\":\"2026-12-31\"}").statusCode());
            var target = sendJson(client, origin, token, "PUT", base + "/requirements/" + requirement + "/target-version",
                    "{\"requestId\":\"" + UUID.randomUUID() + "\",\"expectedRequirementRevision\":1,\"expectedLinkRevision\":0,\"targetId\":\"" + version + "\",\"targetRevision\":1}");
            assertEquals(200, target.statusCode());
            assertEquals(version.toString(), com.jayway.jsonpath.JsonPath.read(target.body(), "$.result.targetId"));
            var review = postJson(client, origin, token, base + "/versions/" + version + "/reviews",
                    "{\"requestId\":\"" + UUID.randomUUID() + "\",\"versionRevision\":1,\"outcome\":\"APPROVED\",\"rationale\":\"test passed\",\"evidence\":\"verified execution\"}");
            assertEquals(200, review.statusCode());
            var release = postJson(client, origin, token, base + "/versions/" + version + "/transition",
                    "{\"requestId\":\"" + UUID.randomUUID() + "\",\"expectedRevision\":1,\"target\":\"RELEASED\"}");
            assertEquals(200, release.statusCode());
            assertEquals("RELEASED", com.jayway.jsonpath.JsonPath.read(release.body(), "$.result.status"));
            // Verify requirement change propagation against the packaged app and per-tenant shared database.
            var changedRequirement=UUID.randomUUID();var linkedTask=UUID.randomUUID();
            assertEquals(200,postJson(client,origin,token,base+"/requirements","{\"id\":\""+changedRequirement+"\",\"title\":\"Change\",\"description\":\"before\"}").statusCode());
            assertEquals(200,postJson(client,origin,token,base+"/requirements/"+changedRequirement+"/manual-tasks","{\"requirementVersion\":1,\"tasks\":[{\"id\":\""+linkedTask+"\",\"title\":\"Follow change\"}]}").statusCode());
            var linkedTaskResponse=client.send(java.net.http.HttpRequest.newBuilder(origin.resolve(base+"/work-items/"+linkedTask)).header("Authorization","Bearer "+token).GET().build(),java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(200,linkedTaskResponse.statusCode());long linkedTaskVersion=((Number)com.jayway.jsonpath.JsonPath.read(linkedTaskResponse.body(),"$.result.version")).longValue();
            var change=sendJson(client,origin,token,"PUT",base+"/requirements/"+changedRequirement,"{\"expectedVersion\":1,\"title\":\"Change\",\"description\":\"after\"}");assertEquals(200,change.statusCode(),change.body());
            String linkBody="{\"expectedVersion\":"+linkedTaskVersion+",\"requirementId\":\""+changedRequirement+"\",\"requirementVersion\":2}";
            var updatedLink=sendJson(client,origin,token,"PUT",base+"/work-items/"+linkedTask+"/requirement-link",linkBody);assertEquals(200,updatedLink.statusCode(),updatedLink.body());
            assertEquals(409,sendJson(client,origin,token,"PUT",base+"/work-items/"+linkedTask+"/requirement-link",linkBody).statusCode());
            var linkedVersion=client.send(java.net.http.HttpRequest.newBuilder(origin.resolve(base+"/work-items/"+linkedTask+"/requirement-link")).header("Authorization","Bearer "+token).GET().build(),java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(200,linkedVersion.statusCode());assertEquals(2,((Number)com.jayway.jsonpath.JsonPath.read(linkedVersion.body(),"$.result.link.requirementVersion")).intValue());

            var denied = client.send(java.net.http.HttpRequest.newBuilder(origin.resolve("/api/v1/tenants/team-b/projects"))
                    .header("Authorization", "Bearer " + token).GET().build(), java.net.http.HttpResponse.BodyHandlers.discarding());
            assertEquals(403, denied.statusCode());
        } finally {
            process.destroy();
            if (!process.waitFor(15, java.util.concurrent.TimeUnit.SECONDS)) {
                process.destroyForcibly();
                process.waitFor();
            }
        }
    }

    private static java.net.http.HttpResponse<String> postJson(java.net.http.HttpClient client, java.net.URI origin,
            String token, String path, String json) throws Exception {
        return sendJson(client, origin, token, "POST", path, json);
    }

    private static java.net.http.HttpResponse<String> sendJson(java.net.http.HttpClient client, java.net.URI origin,
            String token, String method, String path, String json) throws Exception {
        return client.send(java.net.http.HttpRequest.newBuilder(origin.resolve(path)).header("Authorization", "Bearer " + token)
                        .header("Content-Type", "application/json").method(method, java.net.http.HttpRequest.BodyPublishers.ofString(json)).build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
    }
}
