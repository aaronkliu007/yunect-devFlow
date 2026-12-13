package com.yunect.devflow.app;

import static org.junit.jupiter.api.Assertions.*;
import com.yunect.devflow.capacity.internal.CapacitySchemaMigrator;
import com.yunect.devflow.personal.internal.PersonalSchemaMigrator;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
class LegacyCapacityGlobalMigrationTest {
    @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("legacy_capacity").withUsername("legacy_capacity").withPassword("temporary_test_password");
    @Test void copiesPersonalCapacityAndHistoryWithoutTouchingOtherControlTables() throws Exception {
        var source=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword());CapacitySchemaMigrator.migrate(source);
        try(var root=DriverManager.getConnection(DB.getJdbcUrl(),"root","temporary_test_password");var sql=root.createStatement()){
            sql.execute("CREATE DATABASE capacity_control");
            sql.execute("CREATE USER 'capacity_reader'@'%' IDENTIFIED BY 'temporary_reader_password'");
            sql.execute("CREATE USER 'capacity_writer'@'%' IDENTIFIED BY 'temporary_writer_password'");
            sql.execute("GRANT SELECT ON legacy_capacity.* TO 'capacity_reader'@'%'");
        }
        var targetUrl=DB.getJdbcUrl().replace("/legacy_capacity","/capacity_control");
        var targetAdmin=new DriverManagerDataSource(targetUrl,"root","temporary_test_password");PersonalSchemaMigrator.migrateGlobal(targetAdmin);CapacitySchemaMigrator.migrateGlobal(targetAdmin);
        try(var root=DriverManager.getConnection(DB.getJdbcUrl(),"root","temporary_test_password");var sql=root.createStatement()){
            sql.execute("GRANT SELECT, INSERT ON capacity_control.capacity_owners TO 'capacity_writer'@'%'");
            sql.execute("GRANT SELECT, INSERT ON capacity_control.capacity_personal_revisions TO 'capacity_writer'@'%'");
            sql.execute("GRANT SELECT ON capacity_control.flyway_capacity_global_history TO 'capacity_writer'@'%'");
        }
        var src=new JdbcTemplate(source);var dst=new JdbcTemplate(targetAdmin);
        dst.update("INSERT INTO workbench_preferences VALUES ('issuer','existing',1,'default','one','')");
        src.update("INSERT INTO capacity_owners VALUES (11,'issuer','alice'),(12,'issuer','unused')");
        for(int i=0;i<101;i++)src.update("INSERT INTO capacity_personal_revisions VALUES (11,?,1,?,8.25,1.50,NULL,'说明',?)",LocalDate.of(2026,1,1).plusDays(i),UUID.randomUUID().toString(),LocalDateTime.of(2026,12,13,9,15,30,123456000));
        var reader=new DriverManagerDataSource(DB.getJdbcUrl(),"capacity_reader","temporary_reader_password");var writer=new DriverManagerDataSource(targetUrl,"capacity_writer","temporary_writer_password");
        String server=src.queryForObject("SELECT @@server_uuid",String.class);var sourceId=new LegacyDeferredMigration.Identity(server,"legacy_capacity");var targetId=new LegacyDeferredMigration.Identity(server,"capacity_control");
        assertThrows(IllegalArgumentException.class,()->LegacyGlobalDataMigration.copy(reader,writer,sourceId,new LegacyDeferredMigration.Identity(server,"wrong"),LegacyGlobalDataMigration.Kind.CAPACITY));
        dst.execute("ALTER TABLE capacity_personal_revisions ADD COLUMN unexpected INT NULL");
        assertThrows(IllegalStateException.class,()->LegacyGlobalDataMigration.copy(reader,writer,sourceId,targetId,LegacyGlobalDataMigration.Kind.CAPACITY));dst.execute("ALTER TABLE capacity_personal_revisions DROP COLUMN unexpected");
        dst.execute("CREATE TRIGGER reject_capacity_revision BEFORE INSERT ON capacity_personal_revisions FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected failure'");
        assertThrows(Exception.class,()->LegacyGlobalDataMigration.copy(reader,writer,sourceId,targetId,LegacyGlobalDataMigration.Kind.CAPACITY));
        assertEquals(0,dst.queryForObject("SELECT COUNT(*) FROM capacity_owners",Integer.class));dst.execute("DROP TRIGGER reject_capacity_revision");
        var config=Map.ofEntries(Map.entry("DEVFLOW_LEGACY_SOURCE_URL",DB.getJdbcUrl()),Map.entry("DEVFLOW_LEGACY_SOURCE_USERNAME","capacity_reader"),Map.entry("DEVFLOW_LEGACY_SOURCE_PASSWORD","temporary_reader_password"),Map.entry("DEVFLOW_LEGACY_SOURCE_SERVER_UUID",server),Map.entry("DEVFLOW_LEGACY_SOURCE_DATABASE","legacy_capacity"),Map.entry("DEVFLOW_SPLIT_TARGET_URL",targetUrl),Map.entry("DEVFLOW_SPLIT_TARGET_USERNAME","capacity_writer"),Map.entry("DEVFLOW_SPLIT_TARGET_PASSWORD","temporary_writer_password"),Map.entry("DEVFLOW_SPLIT_TARGET_SERVER_UUID",server),Map.entry("DEVFLOW_SPLIT_TARGET_DATABASE","capacity_control"));
        var output=new java.io.ByteArrayOutputStream();var result=LegacyGlobalDataMigration.run(config,new java.io.PrintStream(output,true,java.nio.charset.StandardCharsets.UTF_8),LegacyGlobalDataMigration.Kind.CAPACITY);
        assertEquals(2,result.rows().get("capacity_owners"));assertEquals(101,result.rows().get("capacity_personal_revisions"));
        assertFalse(output.toString(java.nio.charset.StandardCharsets.UTF_8).contains("temporary_writer_password"));
        for(String table:List.of("capacity_owners","capacity_personal_revisions"))assertEquals(src.queryForList("SELECT * FROM `"+table+"` ORDER BY 1,2"),dst.queryForList("SELECT * FROM `"+table+"` ORDER BY 1,2"),table);
        assertEquals(1,dst.queryForObject("SELECT COUNT(*) FROM workbench_preferences",Integer.class));
        assertThrows(IllegalStateException.class,()->LegacyGlobalDataMigration.copy(reader,writer,sourceId,targetId,LegacyGlobalDataMigration.Kind.CAPACITY));
    }
}
