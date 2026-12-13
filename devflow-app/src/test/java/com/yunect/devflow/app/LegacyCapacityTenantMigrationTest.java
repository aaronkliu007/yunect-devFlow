package com.yunect.devflow.app;

import static org.junit.jupiter.api.Assertions.*;
import com.yunect.devflow.capacity.internal.CapacitySchemaMigrator;
import com.yunect.devflow.tenant.internal.TenantSchemaMigrator;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

@Testcontainers
class LegacyCapacityTenantMigrationTest {
    @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("capacity_source").withUsername("capacity_source").withPassword("temporary_test_password");
    @Test void copiesTenantRelationsAndRollsBackOnFailure(@org.junit.jupiter.api.io.TempDir java.nio.file.Path temp) throws Exception {
        var source=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword());
        TenantSchemaMigrator.migrate(source);CapacitySchemaMigrator.migrate(source);
        try(var root=DriverManager.getConnection(DB.getJdbcUrl(),"root","temporary_test_password");var sql=root.createStatement()){
            sql.execute("CREATE DATABASE capacity_tenant_target");
            sql.execute("CREATE USER 'cap_reader'@'%' IDENTIFIED BY 'temporary_reader_password'");
            sql.execute("CREATE USER 'cap_writer'@'%' IDENTIFIED BY 'temporary_writer_password'");
            sql.execute("GRANT SELECT ON capacity_source.* TO 'cap_reader'@'%'");
        }
        var url=DB.getJdbcUrl().replace("/capacity_source","/capacity_tenant_target");
        var admin=new DriverManagerDataSource(url,"root","temporary_test_password");CapacitySchemaMigrator.migrateTenant(admin);
        try(var root=DriverManager.getConnection(DB.getJdbcUrl(),"root","temporary_test_password");var sql=root.createStatement()){
            for(String table:List.of("capacity_project_plans","capacity_project_plan_revisions","capacity_project_daily_snapshots","capacity_project_daily_snapshot_members","capacity_snapshot_policies","capacity_snapshot_policy_history","capacity_snapshot_attempts"))sql.execute("GRANT SELECT, INSERT ON capacity_tenant_target."+table+" TO 'cap_writer'@'%'");
            sql.execute("GRANT SELECT ON capacity_tenant_target.flyway_capacity_tenant_history TO 'cap_writer'@'%'");
        }
        var src=new JdbcTemplate(source);var dst=new JdbcTemplate(admin);
        src.update("INSERT INTO tenant_registry VALUES ('team-a','A','ACTIVE',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)),('team-b','B','ACTIVE',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        String snapshotA=UUID.randomUUID().toString(),snapshotB=UUID.randomUUID().toString();
        for(int n=0;n<102;n++){
            String tenant=n==101?"team-b":"team-a",id=UUID.randomUUID().toString(),scope=String.format("%064x",n+1);
            src.update("INSERT INTO capacity_project_plans VALUES (?,?,?,?,?,?,?)",id,scope,tenant,"project","issuer","person",java.time.LocalDate.of(2026,1,1).plusDays(n));
            src.update("INSERT INTO capacity_project_plan_revisions VALUES (?,1,?,8.25,'note','issuer','actor',?)",id,UUID.randomUUID().toString(),java.time.LocalDateTime.of(2026,12,13,9,15,30,123456000));
        }
        String scopeA="a".repeat(64),scopeB="b".repeat(64);
        for(String tenant:List.of("team-a","team-b")){
            String snapshot=tenant.equals("team-a")?snapshotA:snapshotB,scope=tenant.equals("team-a")?scopeA:scopeB;
            src.update("INSERT INTO capacity_project_daily_snapshots VALUES (?,?,?,?,?,UTC_TIMESTAMP(6),'Asia/Shanghai')",snapshot,scope,tenant,"project",java.time.LocalDate.of(2026,12,13));
            src.update("INSERT INTO capacity_project_daily_snapshot_members VALUES (?,'issuer','person',8.25,NULL)",snapshot);
            src.update("INSERT INTO capacity_snapshot_policies VALUES (?,?,?,TRUE,1,'issuer','actor',UTC_TIMESTAMP(6))",scope,tenant,"project");
            src.update("INSERT INTO capacity_snapshot_policy_history VALUES (?,1,TRUE,?,'issuer','actor',UTC_TIMESTAMP(6))",scope,UUID.randomUUID().toString());
            src.update("INSERT INTO capacity_snapshot_attempts VALUES (?,?,?,CURRENT_DATE,UTC_TIMESTAMP(6),'ready',NULL,?,'issuer','actor')",UUID.randomUUID().toString(),tenant,"project",snapshot);
        }
        var reader=new DriverManagerDataSource(DB.getJdbcUrl(),"cap_reader","temporary_reader_password");var writer=new DriverManagerDataSource(url,"cap_writer","temporary_writer_password");
        String server=src.queryForObject("SELECT @@server_uuid",String.class);var sourceId=new LegacyDeferredMigration.Identity(server,"capacity_source");var targetId=new LegacyDeferredMigration.Identity(server,"capacity_tenant_target");
        assertThrows(IllegalArgumentException.class,()->LegacyCapacityTenantMigration.copy(reader,writer,"team-a",sourceId,new LegacyDeferredMigration.Identity(server,"wrong")));
        assertThrows(IllegalArgumentException.class,()->LegacyCapacityTenantMigration.copy(reader,writer,"missing",sourceId,targetId));
        src.update("UPDATE capacity_snapshot_attempts SET snapshot_id=? WHERE tenant_id='team-a'",snapshotB);
        assertThrows(IllegalStateException.class,()->LegacyCapacityTenantMigration.copy(reader,writer,"team-a",sourceId,targetId));
        src.update("UPDATE capacity_snapshot_attempts SET snapshot_id=? WHERE tenant_id='team-a'",snapshotA);
        dst.execute("CREATE TRIGGER reject_attempt BEFORE INSERT ON capacity_snapshot_attempts FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected failure'");
        assertThrows(Exception.class,()->LegacyCapacityTenantMigration.copy(reader,writer,"team-a",sourceId,targetId));
        assertEquals(0,dst.queryForObject("SELECT COUNT(*) FROM capacity_project_plans",Integer.class));dst.execute("DROP TRIGGER reject_attempt");
        java.util.Map<String,Long> copied;
        if(Boolean.getBoolean("devflow.packaged-commands-test")){
            var jar=java.nio.file.Path.of("target","devflow-app-1.0.0-SNAPSHOT.jar").toAbsolutePath();assertTrue(java.nio.file.Files.isRegularFile(jar));
            var javaExe=java.nio.file.Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").toLowerCase(java.util.Locale.ROOT).contains("win")?"java.exe":"java");
            var log=temp.resolve("migration.log");var process=new ProcessBuilder(javaExe.toString(),"-jar",jar.toString(),"--devflow-copy-legacy-capacity-tenant").redirectErrorStream(true).redirectOutput(log.toFile());
            var env=process.environment();env.keySet().removeIf(k->{var key=k.toUpperCase(java.util.Locale.ROOT);return key.startsWith("DEVFLOW_")||key.startsWith("SPRING_")||key.equals("JAVA_TOOL_OPTIONS");});
            env.putAll(java.util.Map.ofEntries(java.util.Map.entry("DEVFLOW_LEGACY_SOURCE_URL",DB.getJdbcUrl()),java.util.Map.entry("DEVFLOW_LEGACY_SOURCE_USERNAME","cap_reader"),java.util.Map.entry("DEVFLOW_LEGACY_SOURCE_PASSWORD","temporary_reader_password"),java.util.Map.entry("DEVFLOW_LEGACY_SOURCE_SERVER_UUID",server),java.util.Map.entry("DEVFLOW_LEGACY_SOURCE_DATABASE","capacity_source"),java.util.Map.entry("DEVFLOW_SPLIT_TARGET_URL",url),java.util.Map.entry("DEVFLOW_SPLIT_TARGET_USERNAME","cap_writer"),java.util.Map.entry("DEVFLOW_SPLIT_TARGET_PASSWORD","temporary_writer_password"),java.util.Map.entry("DEVFLOW_SPLIT_TARGET_SERVER_UUID",server),java.util.Map.entry("DEVFLOW_SPLIT_TARGET_DATABASE","capacity_tenant_target"),java.util.Map.entry("DEVFLOW_SPLIT_TENANT","team-a")));
            var running=process.start();if(!running.waitFor(60,java.util.concurrent.TimeUnit.SECONDS)){running.destroyForcibly();running.waitFor();fail("packaged migration timed out");}
            String output=java.nio.file.Files.readString(log);assertEquals(0,running.exitValue(),output.replace("temporary_reader_password","[redacted]").replace("temporary_writer_password","[redacted]"));
            assertFalse(output.contains("temporary_reader_password"));assertFalse(output.contains("temporary_writer_password"));
            String json=output.lines().filter(line->line.startsWith("{")).reduce((a,b)->b).orElseThrow();var result=tools.jackson.databind.json.JsonMapper.shared().readTree(json);assertEquals("team-a",result.get("tenant").asText());
            copied=new java.util.LinkedHashMap<>();for(String table:List.of("capacity_project_plans","capacity_project_plan_revisions","capacity_project_daily_snapshots","capacity_project_daily_snapshot_members","capacity_snapshot_policies","capacity_snapshot_policy_history","capacity_snapshot_attempts"))copied.put(table,result.get("rows").get(table).asLong());
        }else copied=LegacyCapacityTenantMigration.copy(reader,writer,"team-a",sourceId,targetId).rows();
        assertEquals(101,copied.get("capacity_project_plans"));assertEquals(101,copied.get("capacity_project_plan_revisions"));
        for(String table:List.of("capacity_project_daily_snapshots","capacity_project_daily_snapshot_members","capacity_snapshot_policies","capacity_snapshot_policy_history","capacity_snapshot_attempts"))assertEquals(1,copied.get(table),table);
        for(String table:List.of("capacity_project_plans","capacity_project_daily_snapshots","capacity_snapshot_policies","capacity_snapshot_attempts"))assertEquals(src.queryForList("SELECT * FROM "+table+" WHERE tenant_id='team-a' ORDER BY 1"),dst.queryForList("SELECT * FROM "+table+" ORDER BY 1"),table);
        for(String[] pair:new String[][]{{"capacity_project_plan_revisions","plan_id IN (SELECT id FROM capacity_project_plans WHERE tenant_id='team-a')"},{"capacity_project_daily_snapshot_members","snapshot_id IN (SELECT id FROM capacity_project_daily_snapshots WHERE tenant_id='team-a')"},{"capacity_snapshot_policy_history","scope_key IN (SELECT scope_key FROM capacity_snapshot_policies WHERE tenant_id='team-a')"}})assertEquals(src.queryForList("SELECT * FROM "+pair[0]+" WHERE "+pair[1]+" ORDER BY 1,2"),dst.queryForList("SELECT * FROM "+pair[0]+" ORDER BY 1,2"),pair[0]);
        assertThrows(IllegalStateException.class,()->LegacyCapacityTenantMigration.copy(reader,writer,"team-a",sourceId,targetId));
    }
}
