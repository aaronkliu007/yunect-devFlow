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

@Testcontainers
class InitialPriorityMigrationTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("old_initial_plan").withUsername("work_item_test").withPassword("test_password");

    @Test void previousInitialPlansDefaultToNormalAfterMigration() {
        var source = new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());
        Flyway.configure().dataSource(source).locations("classpath:db/migration/workitem").table("flyway_workitem_schema_history").baselineOnMigrate(true).baselineVersion("0").target("28").load().migrate();
        var jdbc = new JdbcTemplate(source); var id = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO work_item_initial_plans (item_id,tenant_id,project_id,actor_issuer,actor_subject) VALUES (?,?,?,?,?)",id,"tenant","project","issuer","actor");
        WorkItemSchemaMigrator.migrate(source);
        assertEquals("NORMAL",jdbc.queryForObject("SELECT initial_priority FROM work_item_initial_plans WHERE item_id=?",String.class,id));
    }
}
