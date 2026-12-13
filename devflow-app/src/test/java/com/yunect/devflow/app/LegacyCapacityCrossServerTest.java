package com.yunect.devflow.app;

import com.yunect.devflow.capacity.internal.CapacitySchemaMigrator;
import com.yunect.devflow.tenant.internal.TenantSchemaMigrator;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named="devflow.cross-server-migration-test",matches="true")
class LegacyCapacityCrossServerTest {
 @Test void copiesOnlyTheSelectedTenantAcrossIndependentMysqlServers(@org.junit.jupiter.api.io.TempDir java.nio.file.Path temp) throws Exception {
  String password="temporary_cross_server_password";
  try(var sourceDb=new MySQLContainer("mysql:8.4.13").withDatabaseName("old_capacity").withUsername("old_capacity").withPassword(password);
      var targetDb=new MySQLContainer("mysql:8.4.13").withDatabaseName("new_capacity").withUsername("new_capacity").withPassword(password)) {
   sourceDb.start();targetDb.start();
   var source=new DriverManagerDataSource(sourceDb.getJdbcUrl(),sourceDb.getUsername(),password);
   var target=new DriverManagerDataSource(targetDb.getJdbcUrl(),targetDb.getUsername(),password);
   TenantSchemaMigrator.migrate(source);CapacitySchemaMigrator.migrate(source);CapacitySchemaMigrator.migrateTenant(target);
   try(var root=DriverManager.getConnection(sourceDb.getJdbcUrl(),"root",password);var sql=root.createStatement()){
    sql.execute("CREATE USER 'cap_read'@'%' IDENTIFIED BY 'temporary_read_password'");
    sql.execute("GRANT SELECT ON old_capacity.* TO 'cap_read'@'%'");
   }
   var tables=List.of("capacity_project_plans","capacity_project_plan_revisions","capacity_project_daily_snapshots","capacity_project_daily_snapshot_members","capacity_snapshot_policies","capacity_snapshot_policy_history","capacity_snapshot_attempts");
   try(var root=DriverManager.getConnection(targetDb.getJdbcUrl(),"root",password);var sql=root.createStatement()){
    sql.execute("CREATE USER 'cap_write'@'%' IDENTIFIED BY 'temporary_write_password'");
    for(var table:tables)sql.execute("GRANT SELECT, INSERT ON new_capacity."+table+" TO 'cap_write'@'%'");
    sql.execute("GRANT SELECT ON new_capacity.flyway_capacity_tenant_history TO 'cap_write'@'%'");
   }
   var sourceSql=new JdbcTemplate(source);var targetSql=new JdbcTemplate(target);
   sourceSql.update("INSERT INTO tenant_registry VALUES ('team-a','A','ACTIVE',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)),('team-b','B','ACTIVE',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
   var a=UUID.randomUUID().toString();var b=UUID.randomUUID().toString();
   sourceSql.update("INSERT INTO capacity_project_plans VALUES (?,?,?,?,'issuer','person','2026-12-13')",a,"a".repeat(64),"team-a","project");
   sourceSql.update("INSERT INTO capacity_project_plans VALUES (?,?,?,?,'issuer','person','2026-12-13')",b,"b".repeat(64),"team-b","project");
   sourceSql.update("INSERT INTO capacity_project_plan_revisions VALUES (?,1,?,8.25,'note','issuer','actor',UTC_TIMESTAMP(6))",a,UUID.randomUUID().toString());
   var snapshot=UUID.randomUUID().toString();var scope="c".repeat(64);
   sourceSql.update("INSERT INTO capacity_project_daily_snapshots VALUES (?,?,?,'project','2026-12-13',UTC_TIMESTAMP(6),'Asia/Shanghai')",snapshot,scope,"team-a");
   sourceSql.update("INSERT INTO capacity_project_daily_snapshot_members VALUES (?,'issuer','person',8.25,NULL)",snapshot);
   sourceSql.update("INSERT INTO capacity_snapshot_policies VALUES (?,?,'project',TRUE,1,'issuer','actor',UTC_TIMESTAMP(6))",scope,"team-a");
   sourceSql.update("INSERT INTO capacity_snapshot_policy_history VALUES (?,1,TRUE,?,'issuer','actor',UTC_TIMESTAMP(6))",scope,UUID.randomUUID().toString());
   sourceSql.update("INSERT INTO capacity_snapshot_attempts VALUES (?,?,'project','2026-12-13',UTC_TIMESTAMP(6),'ready',NULL,?,'issuer','actor')",UUID.randomUUID().toString(),"team-a",snapshot);
   var reader=new DriverManagerDataSource(sourceDb.getJdbcUrl(),"cap_read","temporary_read_password");
   var writer=new DriverManagerDataSource(targetDb.getJdbcUrl(),"cap_write","temporary_write_password");
   var sourceId=new LegacyDeferredMigration.Identity(sourceSql.queryForObject("SELECT @@server_uuid",String.class),"old_capacity");
   var targetId=new LegacyDeferredMigration.Identity(targetSql.queryForObject("SELECT @@server_uuid",String.class),"new_capacity");
   assertNotEquals(sourceId.server(),targetId.server());
   assertThrows(IllegalArgumentException.class,()->LegacyCapacityTenantMigration.copy(reader,writer,"team-a",sourceId,new LegacyDeferredMigration.Identity(sourceId.server(),"new_capacity")));
   java.util.Map<String,Long> copied;
   if(Boolean.getBoolean("devflow.packaged-commands-test")) {
    var jar=java.nio.file.Path.of("target","devflow-app-1.0.0-SNAPSHOT.jar").toAbsolutePath();assertTrue(java.nio.file.Files.isRegularFile(jar));
    var javaExe=java.nio.file.Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").toLowerCase(java.util.Locale.ROOT).contains("win")?"java.exe":"java");
    var log=temp.resolve("migration.log");var builder=new ProcessBuilder(javaExe.toString(),"-jar",jar.toString(),"--devflow-copy-legacy-capacity-tenant").redirectErrorStream(true).redirectOutput(log.toFile());
    var env=builder.environment();env.keySet().removeIf(k->{var key=k.toUpperCase(java.util.Locale.ROOT);return key.startsWith("DEVFLOW_")||key.startsWith("SPRING_")||key.equals("JAVA_TOOL_OPTIONS");});
    env.putAll(java.util.Map.ofEntries(java.util.Map.entry("DEVFLOW_LEGACY_SOURCE_URL",sourceDb.getJdbcUrl()),java.util.Map.entry("DEVFLOW_LEGACY_SOURCE_USERNAME","cap_read"),java.util.Map.entry("DEVFLOW_LEGACY_SOURCE_PASSWORD","temporary_read_password"),java.util.Map.entry("DEVFLOW_LEGACY_SOURCE_SERVER_UUID",sourceId.server()),java.util.Map.entry("DEVFLOW_LEGACY_SOURCE_DATABASE","old_capacity"),java.util.Map.entry("DEVFLOW_SPLIT_TARGET_URL",targetDb.getJdbcUrl()),java.util.Map.entry("DEVFLOW_SPLIT_TARGET_USERNAME","cap_write"),java.util.Map.entry("DEVFLOW_SPLIT_TARGET_PASSWORD","temporary_write_password"),java.util.Map.entry("DEVFLOW_SPLIT_TARGET_SERVER_UUID",targetId.server()),java.util.Map.entry("DEVFLOW_SPLIT_TARGET_DATABASE","new_capacity"),java.util.Map.entry("DEVFLOW_SPLIT_TENANT","team-a")));
    var process=builder.start();if(!process.waitFor(60,java.util.concurrent.TimeUnit.SECONDS)){process.destroyForcibly();process.waitFor();fail("packaged cross-server migration timed out");}
    var output=java.nio.file.Files.readString(log);assertEquals(0,process.exitValue(),output.replace("temporary_read_password","[redacted]").replace("temporary_write_password","[redacted]"));
    assertFalse(output.contains("temporary_read_password"));assertFalse(output.contains("temporary_write_password"));
    var json=output.lines().filter(line->line.startsWith("{")).reduce((x,y)->y).orElseThrow();var data=tools.jackson.databind.json.JsonMapper.shared().readTree(json);assertEquals("team-a",data.get("tenant").asText());
    copied=new java.util.LinkedHashMap<>();for(var table:tables)copied.put(table,data.get("rows").get(table).asLong());
   }else copied=LegacyCapacityTenantMigration.copy(reader,writer,"team-a",sourceId,targetId).rows();
   assertEquals(1,copied.get("capacity_project_plans"));assertEquals(1,copied.get("capacity_project_plan_revisions"));
   assertEquals(sourceSql.queryForList("SELECT * FROM capacity_project_plans WHERE tenant_id='team-a'"),targetSql.queryForList("SELECT * FROM capacity_project_plans"));
   assertEquals(sourceSql.queryForList("SELECT * FROM capacity_project_plan_revisions WHERE plan_id=?",a),targetSql.queryForList("SELECT * FROM capacity_project_plan_revisions"));
   for(var table:tables.subList(2,tables.size())){assertEquals(1,copied.get(table),table);assertEquals(sourceSql.queryForList("SELECT * FROM "+table),targetSql.queryForList("SELECT * FROM "+table),table);}
   assertThrows(IllegalStateException.class,()->LegacyCapacityTenantMigration.copy(reader,writer,"team-a",sourceId,targetId));
  }
 }
}
