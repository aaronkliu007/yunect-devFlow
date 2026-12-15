package com.yunect.devflow.app;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.yunect.devflow.security.local.*;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;

@Testcontainers
class IsolatedPasswordResetCommandTest {
    @Container
    static final MySQLContainer DB = new MySQLContainer("mysql:8.4.13")
            .withDatabaseName("reset_control").withUsername("reset_control").withPassword("test_password");

    @Test
    void migratesControlFromMountedConfiguration(@TempDir Path directory) throws Exception {
        try (var connection = java.sql.DriverManager.getConnection(DB.getJdbcUrl(), "root", DB.getPassword());
             var sql = connection.createStatement()) {
            sql.execute("CREATE DATABASE mounted_control");
        }
        String url = DB.getJdbcUrl().replace("/reset_control", "/mounted_control");
        var config = directory.resolve("application.properties");
        Files.writeString(config, """
                devflow.data-isolation.mode=tenant-module
                devflow.modules.personal-workbench.enabled=true
                devflow.modules.capacity.enabled=true
                spring.datasource.url=%s
                spring.datasource.username=root
                spring.datasource.password=%s
                """.formatted(url, DB.getPassword()));
        ControlSchemaMigration.run(Map.of("SPRING_CONFIG_ADDITIONAL_LOCATION", config.toUri().toString()));
        var source = new DriverManagerDataSource(url, "root", DB.getPassword());
        ControlSchemaReadiness.verify(source, "classpath:db/migration/personal_global", "flyway_personal_global_history");
        ControlSchemaReadiness.verify(source, "classpath:db/migration/capacity_global", "flyway_capacity_global_history");
    }

    @Test
    void controlMigrationPreparesPersonalStorageWhenEnabled() throws Exception {
        try (var c = java.sql.DriverManager.getConnection(DB.getJdbcUrl(), "root", DB.getPassword()); var sql = c.createStatement()) {
            sql.execute("CREATE DATABASE readiness_empty");
        }
        var empty = new DriverManagerDataSource(DB.getJdbcUrl().replace("/reset_control", "/readiness_empty"), "root", DB.getPassword());
        assertThrows(IllegalStateException.class, () -> ControlSchemaReadiness.verify(empty, "classpath:db/migration/personal_global", "flyway_personal_global_history"));
        assertEquals(0, new org.springframework.jdbc.core.JdbcTemplate(empty).queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()", Integer.class));
        var env = Map.of("DEVFLOW_DATA_ISOLATION_MODE", "tenant-module", "SPRING_DATASOURCE_URL", DB.getJdbcUrl(),
                "SPRING_DATASOURCE_USERNAME", DB.getUsername(), "SPRING_DATASOURCE_PASSWORD", DB.getPassword(),
                "DEVFLOW_MODULES_PERSONAL_WORKBENCH_ENABLED", "true");
        ControlSchemaMigration.run(env);
        ControlSchemaMigration.run(env);
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword()));
        var tables = jdbc.queryForList("SELECT table_name FROM information_schema.tables WHERE table_schema=DATABASE()",String.class);
        assertTrue(tables.contains("workbench_preferences"));
        assertTrue(tables.contains("personal_order_heads"));
        assertFalse(tables.contains("work_items"));
        assertFalse(tables.contains("personal_deferred_work"));
    }

    @Test
    void legacyPersonalDataIsNotReplacedBySplitMigration() throws Exception {
        try (var c = java.sql.DriverManager.getConnection(DB.getJdbcUrl(), "root", DB.getPassword()); var sql = c.createStatement()) {
            sql.execute("CREATE DATABASE personal_legacy");
        }
        var legacy = new DriverManagerDataSource(DB.getJdbcUrl().replace("/reset_control", "/personal_legacy"), "root", DB.getPassword());
        com.yunect.devflow.personal.internal.PersonalSchemaMigrator.migrate(legacy);
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(legacy);
        jdbc.update("INSERT INTO workbench_preferences(issuer,subject_id,revision,preset,widget_order,hidden_widgets) VALUES ('issuer','user',1,'developer','work-items','')");
        assertThrows(IllegalStateException.class, () -> com.yunect.devflow.personal.internal.PersonalSchemaMigrator.migrateGlobal(legacy));
        assertThrows(IllegalStateException.class, () -> com.yunect.devflow.personal.internal.PersonalSchemaMigrator.migrateTenant(legacy));
        assertEquals("developer", jdbc.queryForObject("SELECT preset FROM workbench_preferences WHERE issuer='issuer' AND subject_id='user'", String.class));
    }

    @Test
    void isolatedResetRevokesOnlyTheTargetAccountsCredentials(@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception {
        var env = Map.of("DEVFLOW_DATA_ISOLATION_MODE", "tenant-module", "SPRING_DATASOURCE_URL", DB.getJdbcUrl(),
                "SPRING_DATASOURCE_USERNAME", DB.getUsername(), "SPRING_DATASOURCE_PASSWORD", DB.getPassword());
        ControlSchemaMigration.run(env);
        var ds = new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
        var accounts = new LocalAccountStore(ds, new Pbkdf2PasswordHasher());
        var alice = UUID.randomUUID(); var bob = UUID.randomUUID();
        char[] old = "temporary-password-123".toCharArray();
        accounts.create(alice, "alice", old); accounts.create(bob, "bob", old);
        var sessions = new LocalSessionService(ds, accounts, Duration.ofHours(1), new LocalLoginThrottle(ds,10,60,Duration.ofMinutes(10)));
        var aliceToken = sessions.login("alice", old, InetAddress.getLoopbackAddress()).orElseThrow();
        var bobToken = sessions.login("bob", old, InetAddress.getLoopbackAddress()).orElseThrow();
        var keys = new LocalApiKeyService(ds);
        var aliceKey = keys.issue(alice, "integration", Set.of("work-items:read"), Duration.ofDays(1)).secret();
        var bobKey = keys.issue(bob, "integration", Set.of("work-items:read"), Duration.ofDays(1)).secret();
        var console = mock(java.io.Console.class);
        when(console.readLine("要重置的登录名: ")).thenReturn("alice");
        when(console.readLine("重置会使该账号已有会话和 API 密钥失效，输入登录名确认: ")).thenReturn("alice");
        char[] replacement = "replacement-password-456".toCharArray();
        char[] repeated = "replacement-password-456".toCharArray();
        when(console.readPassword("新密码（至少12个字符，包含字母和数字）: ")).thenReturn(replacement);
        when(console.readPassword("再次输入新密码: ")).thenReturn(repeated);
        java.nio.file.Files.writeString(directory.resolve("application.yml"), """
                spring:
                  datasource:
                    url: '%s'
                    username: '%s'
                    password: '%s'
                devflow:
                  data-isolation:
                    mode: tenant-module
                """.formatted(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword()));
        LocalPasswordResetCommand.run(Map.of("SPRING_CONFIG_LOCATION",directory.toUri().toString()), console);
        for (char c : replacement) assertEquals('\0', c);
        for (char c : repeated) assertEquals('\0', c);
        assertTrue(accounts.authenticate("alice", old).isEmpty());
        assertEquals(alice, accounts.authenticate("alice", "replacement-password-456".toCharArray()).orElseThrow());
        assertTrue(sessions.authenticate(aliceToken).isEmpty());
        assertTrue(keys.authenticate(aliceKey).isEmpty());
        assertEquals(bob, sessions.authenticate(bobToken).orElseThrow());
        assertTrue(keys.authenticate(bobKey).isPresent());
    }
}
