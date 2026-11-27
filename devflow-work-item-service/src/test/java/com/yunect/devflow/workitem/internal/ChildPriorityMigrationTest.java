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
class ChildPriorityMigrationTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("old_child_plan").withUsername("work_item_test").withPassword("test_password");
    @Test void earlierChildRequestsRemainNormalAfterUpgrade() {
        var source=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());
        Flyway.configure().dataSource(source).locations("classpath:db/migration/workitem").table("flyway_workitem_schema_history").baselineOnMigrate(true).baselineVersion("0").target("29").load().migrate();
        var jdbc=new JdbcTemplate(source);var parent=UUID.randomUUID().toString();var child=UUID.randomUUID().toString();var request=UUID.randomUUID().toString();
        for(var id:new String[]{parent,child})jdbc.update("INSERT INTO work_items (id,tenant_id,project_id,title,original_title,creator_issuer,creator_subject,item_type,created_at) VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",id,"t","p","任务","任务","iss","alice","TASK");
        jdbc.update("INSERT INTO work_item_child_creations (request_id,tenant_id,project_id,parent_id,expected_parent_revision,child_id,actor_issuer,actor_subject,created_at) VALUES (?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",request,"t","p",parent,1,child,"iss","alice");
        WorkItemSchemaMigrator.migrate(source);
        assertEquals("NORMAL",jdbc.queryForObject("SELECT initial_priority FROM work_item_child_creations WHERE request_id=?",String.class,request));
    }
}
