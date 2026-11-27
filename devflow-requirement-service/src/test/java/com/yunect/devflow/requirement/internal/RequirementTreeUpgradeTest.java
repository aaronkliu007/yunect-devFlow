package com.yunect.devflow.requirement.internal;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
@Testcontainers class RequirementTreeUpgradeTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("tree_upgrade").withUsername("upgrade").withPassword("test_password");
 @Test void migratesExistingRelationsWithoutInventingHistoricalTitles(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());Flyway.configure().dataSource(ds).locations("classpath:db/migration/requirement").table("flyway_requirement_schema_history").baselineOnMigrate(true).baselineVersion("0").target("7").load().migrate();var jdbc=new JdbcTemplate(ds);var parent=UUID.randomUUID().toString();var child=UUID.randomUUID().toString();var request=UUID.randomUUID().toString();jdbc.update("INSERT INTO requirement_heads (id,tenant_id,project_id,current_version) VALUES (?,?,?,1),(?,?,?,1)",parent,"t","p",child,"t","p");jdbc.update("INSERT INTO requirement_versions VALUES (?,1,?,?),(?,1,?,?)",parent,"当前名称","",child,"子需求","");jdbc.update("INSERT INTO requirement_tree_heads VALUES (?,?,1)",child,parent);jdbc.update("INSERT INTO requirement_tree_events VALUES (?,?,1,1,NULL,?,?,?,UTC_TIMESTAMP(6))",request,child,parent,"iss","editor");
  RequirementSchemaMigrator.migrate(ds);var rows=jdbc.queryForList("SELECT parent_id,old_parent_title,parent_title FROM requirement_tree_events WHERE request_id=?",request);assertEquals(1,rows.size());assertEquals(parent,rows.getFirst().get("parent_id"));assertNull(rows.getFirst().get("old_parent_title"));assertNull(rows.getFirst().get("parent_title"));
 }
}
