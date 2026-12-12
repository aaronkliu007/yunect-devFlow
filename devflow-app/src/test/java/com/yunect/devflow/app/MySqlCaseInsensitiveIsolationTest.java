package com.yunect.devflow.app;

import com.yunect.devflow.security.api.TenantId;
import java.sql.DriverManager;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class MySqlCaseInsensitiveIsolationTest {
    private static final String PASSWORD = "temporary_case_test_password";
    @Container private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13")
            .withDatabaseName("control_case_test")
            .withUsername("case_fixture")
            .withPassword(PASSWORD)
            .withCommand("--lower-case-table-names=1");

    private static DataSource source(String schema, String user) {
        return new DriverManagerDataSource(MYSQL.getJdbcUrl().replace("/control_case_test", "/" + schema), user, PASSWORD);
    }

    @Test void databaseAliasesCannotCrossTenantOrControlBoundaries() throws Exception {
        try (var admin = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", PASSWORD);
             var sql = admin.createStatement()) {
            try (var row = sql.executeQuery("SELECT @@lower_case_table_names")) {
                assertTrue(row.next());
                assertEquals(1, row.getInt(1));
            }
            sql.execute("CREATE DATABASE MixedCaseDb");
            sql.execute("CREATE TABLE MixedCaseDb.alias_probe (probe_value INT NOT NULL)");
            sql.execute("INSERT INTO MixedCaseDb.alias_probe VALUES (17)");
            sql.execute("CREATE USER 'case_owner_a'@'%' IDENTIFIED BY '" + PASSWORD + "'");
            sql.execute("CREATE USER 'case_owner_b'@'%' IDENTIFIED BY '" + PASSWORD + "'");
            sql.execute("GRANT SELECT ON mixedcasedb.* TO 'case_owner_a'@'%'");
            sql.execute("GRANT SELECT ON mixedcasedb.* TO 'case_owner_b'@'%'");
        }
        var a = new TenantModuleDataSources.Key(new TenantId("team-a"), "project");
        var b = new TenantModuleDataSources.Key(new TenantId("team-b"), "project");
        var sameTenant = new TenantModuleDataSources.Key(new TenantId("team-a"), "work-item");
        var upper = source("MixedCaseDb", "case_owner_a");
        var lower = source("mixedcasedb", "case_owner_b");
        assertEquals(17, new org.springframework.jdbc.core.JdbcTemplate(upper).queryForObject("SELECT probe_value FROM alias_probe", Integer.class));
        assertEquals(17, new org.springframework.jdbc.core.JdbcTemplate(lower).queryForObject("SELECT probe_value FROM alias_probe", Integer.class));
        assertThrows(IllegalStateException.class, () -> MySqlTenantResourceValidator.validate(Map.of(a, upper, b, lower)));
        assertThrows(IllegalStateException.class, () -> MySqlTenantResourceValidator.validateControl(upper, Map.of(b, lower)));
        assertDoesNotThrow(() -> MySqlTenantResourceValidator.validate(Map.of(a, upper, sameTenant, lower)));
    }
}

