package com.yunect.devflow.workitem.internal;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@Testcontainers
class WorkItemTypeMigrationTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("old_work_items").withUsername("work_item_test").withPassword("test_password");

    @Test void existingRowsBecomeTasksWhenUpgradingFromVersionFour() {
        var source = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        Flyway.configure().dataSource(source).locations("classpath:db/migration/workitem").table("flyway_workitem_schema_history")
                .baselineOnMigrate(true).baselineVersion("0").target("4").load().migrate();
        var jdbc = new JdbcTemplate(source); var id = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO work_items (id,tenant_id,project_id,title,creator_issuer,creator_subject,created_at) VALUES (?,?,?,?,?,?,UTC_TIMESTAMP(6))", id, "a", "p", "旧任务", "issuer", "creator");
        WorkItemSchemaMigrator.migrate(source);
        assertEquals("TASK", jdbc.queryForObject("SELECT item_type FROM work_items WHERE id=?", String.class, id));
        assertEquals("旧任务", jdbc.queryForObject("SELECT original_title FROM work_items WHERE id=?", String.class, id));
        assertNull(jdbc.queryForObject("SELECT e.hours FROM work_items w LEFT JOIN work_item_estimates e ON e.tenant_id=w.tenant_id AND e.project_id=w.project_id AND e.item_id=w.id WHERE w.id=?", java.math.BigDecimal.class, id));
    }
}
