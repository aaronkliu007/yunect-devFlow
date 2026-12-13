package com.yunect.devflow.app;

import static org.junit.jupiter.api.Assertions.*;
import com.yunect.devflow.personal.internal.PersonalSchemaMigrator;
import java.sql.DriverManager;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

@Testcontainers
class LegacyPersonalGlobalMigrationTest {
    @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("legacy_personal").withUsername("legacy_personal").withPassword("temporary_test_password");
    @Test void copiesGlobalDataAtomicallyWithPreservedHistory() throws Exception {
        var source=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword());PersonalSchemaMigrator.migrate(source);
        try(var root=DriverManager.getConnection(DB.getJdbcUrl(),"root","temporary_test_password");var sql=root.createStatement()){
            sql.execute("CREATE DATABASE personal_control");
            sql.execute("CREATE USER 'personal_reader'@'%' IDENTIFIED BY 'temporary_reader_password'");
            sql.execute("CREATE USER 'personal_writer'@'%' IDENTIFIED BY 'temporary_writer_password'");
            sql.execute("GRANT SELECT ON legacy_personal.* TO 'personal_reader'@'%'");
        }
        var targetUrl=DB.getJdbcUrl().replace("/legacy_personal","/personal_control");
        var targetAdmin=new DriverManagerDataSource(targetUrl,"root","temporary_test_password");PersonalSchemaMigrator.migrateGlobal(targetAdmin);
        try(var root=DriverManager.getConnection(DB.getJdbcUrl(),"root","temporary_test_password");var sql=root.createStatement()){sql.execute("GRANT SELECT, INSERT ON personal_control.* TO 'personal_writer'@'%'");}
        var src=new JdbcTemplate(source);var dst=new JdbcTemplate(targetAdmin);var timestamp=java.time.LocalDateTime.of(2026,12,13,9,15,30,123456000);
        src.update("INSERT INTO workbench_preferences VALUES ('issuer','alice',1,'default','one,two','')");
        src.update("INSERT INTO workbench_preference_events VALUES (?,'issuer','alice',1,'default','one,two','',?)",UUID.randomUUID().toString(),timestamp);
        src.update("INSERT INTO personal_recent_owners VALUES (11,'issuer','alice')");
        for(int i=0;i<101;i++)src.update("INSERT INTO personal_recent_projects VALUES (11,?,?,?)",i%2==0?"team-a":"team-b","p"+i,timestamp);
        src.update("INSERT INTO personal_order_heads VALUES (21,'issuer','alice',1)");
        src.update("INSERT INTO personal_order_items VALUES (21,'team-a','p',?,0)",UUID.randomUUID().toString());
        src.update("INSERT INTO personal_order_events VALUES (?,21,0,?,1,?)",UUID.randomUUID().toString(),"a".repeat(64),timestamp);
        src.update("INSERT INTO personal_view_heads VALUES (31,'issuer','alice',1)");
        var view=UUID.randomUUID().toString();src.update("INSERT INTO personal_views (owner_id,id,name,status_filter,tenant_id,project_id,type_filter,priority_filter,deadline_filter,sort_filter,keyword,iteration_id,acknowledgement_filter,dependency_filter,descendants_filter,severity_filter) VALUES (31,?,'我的视图','OPEN','team-b','p','ALL','ALL','ALL','DEFAULT','关键字',NULL,NULL,NULL,TRUE,'MAJOR')",view);
        src.update("INSERT INTO personal_view_events VALUES (?,31,0,?,1,?)",UUID.randomUUID().toString(),"b".repeat(64),timestamp);
        var reader=new DriverManagerDataSource(DB.getJdbcUrl(),"personal_reader","temporary_reader_password");var writer=new DriverManagerDataSource(targetUrl,"personal_writer","temporary_writer_password");
        String server=src.queryForObject("SELECT @@server_uuid",String.class);
        var sourceId=new LegacyDeferredMigration.Identity(server,"legacy_personal");var targetId=new LegacyDeferredMigration.Identity(server,"personal_control");
        assertThrows(IllegalArgumentException.class,()->LegacyGlobalDataMigration.copy(reader,writer,sourceId,new LegacyDeferredMigration.Identity(server,"wrong")));
        dst.execute("ALTER TABLE personal_views ADD COLUMN unexpected INT NULL");
        assertThrows(IllegalStateException.class,()->LegacyGlobalDataMigration.copy(reader,writer,sourceId,targetId));
        assertEquals(0,dst.queryForObject("SELECT COUNT(*) FROM workbench_preferences",Integer.class));dst.execute("ALTER TABLE personal_views DROP COLUMN unexpected");
        dst.execute("CREATE TRIGGER reject_personal_event BEFORE INSERT ON personal_view_events FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected failure'");
        assertThrows(Exception.class,()->LegacyGlobalDataMigration.copy(reader,writer,sourceId,targetId));
        assertEquals(0,dst.queryForObject("SELECT COUNT(*) FROM workbench_preferences",Integer.class));
        assertEquals(0,dst.queryForObject("SELECT COUNT(*) FROM personal_views",Integer.class));
        dst.execute("DROP TRIGGER reject_personal_event");
        var config=Map.ofEntries(Map.entry("DEVFLOW_LEGACY_SOURCE_URL",DB.getJdbcUrl()),Map.entry("DEVFLOW_LEGACY_SOURCE_USERNAME","personal_reader"),Map.entry("DEVFLOW_LEGACY_SOURCE_PASSWORD","temporary_reader_password"),Map.entry("DEVFLOW_LEGACY_SOURCE_SERVER_UUID",server),Map.entry("DEVFLOW_LEGACY_SOURCE_DATABASE","legacy_personal"),Map.entry("DEVFLOW_SPLIT_TARGET_URL",targetUrl),Map.entry("DEVFLOW_SPLIT_TARGET_USERNAME","personal_writer"),Map.entry("DEVFLOW_SPLIT_TARGET_PASSWORD","temporary_writer_password"),Map.entry("DEVFLOW_SPLIT_TARGET_SERVER_UUID",server),Map.entry("DEVFLOW_SPLIT_TARGET_DATABASE","personal_control"));
        var output=new java.io.ByteArrayOutputStream();var result=LegacyGlobalDataMigration.run(config,new java.io.PrintStream(output,true,java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(101,result.rows().get("personal_recent_projects"));
        var json=tools.jackson.databind.json.JsonMapper.builder().build().readTree(output.toString(java.nio.charset.StandardCharsets.UTF_8));assertEquals("personal_control",json.get("target").get("database").asText());assertFalse(output.toString(java.nio.charset.StandardCharsets.UTF_8).contains("temporary_writer_password"));
        for(String table:List.of("workbench_preferences","workbench_preference_events","personal_recent_owners","personal_recent_projects","personal_order_heads","personal_order_items","personal_order_events","personal_view_heads","personal_views","personal_view_events"))
            assertEquals(src.queryForList("SELECT * FROM `"+table+"` ORDER BY 1,2"),dst.queryForList("SELECT * FROM `"+table+"` ORDER BY 1,2"),table);
        assertThrows(IllegalStateException.class,()->LegacyGlobalDataMigration.copy(reader,writer,sourceId,targetId));
        assertEquals(101,dst.queryForObject("SELECT COUNT(*) FROM personal_recent_projects",Integer.class));
        assertThrows(IllegalArgumentException.class,()->LegacyGlobalDataMigration.copy(reader,source,sourceId,sourceId));
    }
}
