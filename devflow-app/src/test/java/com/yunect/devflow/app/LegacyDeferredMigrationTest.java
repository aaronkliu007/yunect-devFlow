package com.yunect.devflow.app;

import static org.junit.jupiter.api.Assertions.*;
import com.yunect.devflow.personal.internal.PersonalSchemaMigrator;
import com.yunect.devflow.tenant.internal.TenantSchemaMigrator;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

@Testcontainers
class LegacyDeferredMigrationTest {
    @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("legacy_source").withUsername("legacy_source").withPassword("temporary_test_password");
    @Test void copiesOneTenantAtomicallyAndRejectsNonemptyTargets() throws Exception {
        var source=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword());
        TenantSchemaMigrator.migrate(source);PersonalSchemaMigrator.migrate(source);
        try(var root=DriverManager.getConnection(DB.getJdbcUrl(),"root","temporary_test_password");var sql=root.createStatement()){
            sql.execute("CREATE DATABASE deferred_target");
            sql.execute("CREATE USER 'migration_reader'@'%' IDENTIFIED BY 'temporary_reader_password'");
            sql.execute("CREATE USER 'migration_writer'@'%' IDENTIFIED BY 'temporary_writer_password'");
            sql.execute("GRANT SELECT ON legacy_source.* TO 'migration_reader'@'%'");
        }
        var targetUrl=DB.getJdbcUrl().replace("/legacy_source","/deferred_target");
        var targetAdmin=new DriverManagerDataSource(targetUrl,"root","temporary_test_password");PersonalSchemaMigrator.migrateTenant(targetAdmin);
        try(var root=DriverManager.getConnection(DB.getJdbcUrl(),"root","temporary_test_password");var sql=root.createStatement()){
            sql.execute("GRANT SELECT, INSERT ON deferred_target.* TO 'migration_writer'@'%'");
        }
        var sourceJdbc=new JdbcTemplate(source);var targetJdbc=new JdbcTemplate(targetAdmin);
        targetJdbc.execute("CREATE TABLE nontransactional_test (id INT) ENGINE=MyISAM");
        try(var connection=targetAdmin.getConnection()){
            assertThrows(IllegalStateException.class,()->LegacyDeferredMigration.requireInnoDB(connection,"nontransactional_test"));
            LegacyDeferredMigration.requireInnoDB(connection,"personal_deferred_work");
        }
        targetJdbc.execute("DROP TABLE nontransactional_test");
        sourceJdbc.update("INSERT INTO tenant_registry VALUES ('team-a','A','ACTIVE',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)),('team-b','B','ACTIVE',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        sourceJdbc.update("INSERT INTO personal_deferred_owners (issuer,subject_id) VALUES ('issuer','alice'),('issuer','unused')");
        long owner=sourceJdbc.queryForObject("SELECT id FROM personal_deferred_owners WHERE subject_id='alice'",Long.class);
        var item=UUID.randomUUID().toString();var other=UUID.randomUUID().toString();var request=UUID.randomUUID().toString();var resume=LocalDate.of(2027,1,5);
        sourceJdbc.update("INSERT INTO personal_deferred_work (owner_id,tenant_id,project_id,item_id,created_at,resume_on) VALUES (?,?,?,?,?,?)",owner,"team-a","p",item,java.time.LocalDateTime.of(2026,12,13,12,30,40,123456000),resume);
        for(int n=0;n<101;n++)sourceJdbc.update("INSERT INTO personal_deferred_work (owner_id,tenant_id,project_id,item_id,created_at) VALUES (?,?,?,?,UTC_TIMESTAMP(6))",owner,"team-a","p",UUID.randomUUID().toString());
        sourceJdbc.update("INSERT INTO personal_deferred_work (owner_id,tenant_id,project_id,item_id,created_at) VALUES (?,?,?,?,UTC_TIMESTAMP(6))",owner,"team-b","p",other);
        sourceJdbc.update("INSERT INTO personal_deferred_events (request_id,owner_id,tenant_id,project_id,item_id,deferred,created_at,resume_on) VALUES (?,?,?,?,?,TRUE,?,?)",request,owner,"team-a","p",item,java.time.LocalDateTime.of(2026,12,13,12,30,40,123456000),resume);
        var reader=new DriverManagerDataSource(DB.getJdbcUrl(),"migration_reader","temporary_reader_password");
        var writer=new DriverManagerDataSource(targetUrl,"migration_writer","temporary_writer_password");
        String server=sourceJdbc.queryForObject("SELECT @@server_uuid",String.class);
        var expectedSource=new LegacyDeferredMigration.Identity(server,"legacy_source");var expectedTarget=new LegacyDeferredMigration.Identity(server,"deferred_target");
        assertThrows(IllegalArgumentException.class,()->LegacyDeferredMigration.copy(reader,writer,"team-a",expectedSource,new LegacyDeferredMigration.Identity(server,"wrong_database")));
        assertEquals(0,targetJdbc.queryForObject("SELECT COUNT(*) FROM personal_deferred_owners",Integer.class));
        assertThrows(IllegalArgumentException.class,()->LegacyDeferredMigration.copy(reader,writer,"missing-tenant",expectedSource,expectedTarget));

        targetJdbc.execute("CREATE TRIGGER reject_event BEFORE INSERT ON personal_deferred_events FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected failure'");
        assertThrows(Exception.class,()->LegacyDeferredMigration.copy(reader,writer,"team-a",expectedSource,expectedTarget));
        assertEquals(0,targetJdbc.queryForObject("SELECT COUNT(*) FROM personal_deferred_owners",Integer.class));
        assertEquals(0,targetJdbc.queryForObject("SELECT COUNT(*) FROM personal_deferred_work",Integer.class));
        targetJdbc.execute("DROP TRIGGER reject_event");
        var configuration=java.util.Map.ofEntries(
                java.util.Map.entry("DEVFLOW_LEGACY_SOURCE_URL",DB.getJdbcUrl()),
                java.util.Map.entry("DEVFLOW_LEGACY_SOURCE_USERNAME","migration_reader"),
                java.util.Map.entry("DEVFLOW_LEGACY_SOURCE_PASSWORD","temporary_reader_password"),
                java.util.Map.entry("DEVFLOW_LEGACY_SOURCE_SERVER_UUID",server),
                java.util.Map.entry("DEVFLOW_LEGACY_SOURCE_DATABASE","legacy_source"),
                java.util.Map.entry("DEVFLOW_SPLIT_TARGET_URL",targetUrl),
                java.util.Map.entry("DEVFLOW_SPLIT_TARGET_USERNAME","migration_writer"),
                java.util.Map.entry("DEVFLOW_SPLIT_TARGET_PASSWORD","temporary_writer_password"),
                java.util.Map.entry("DEVFLOW_SPLIT_TARGET_SERVER_UUID",server),
                java.util.Map.entry("DEVFLOW_SPLIT_TARGET_DATABASE","deferred_target"),
                java.util.Map.entry("DEVFLOW_SPLIT_TENANT","team-a"));
        var output=new java.io.ByteArrayOutputStream();
        var result=LegacyDeferredMigration.run(configuration,new java.io.PrintStream(output,true,java.nio.charset.StandardCharsets.UTF_8));
        var json=tools.jackson.databind.json.JsonMapper.builder().build().readTree(output.toString(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals("team-a",json.get("tenant").asText());assertEquals("deferred_target",json.get("target").get("database").asText());
        assertFalse(output.toString(java.nio.charset.StandardCharsets.UTF_8).contains("temporary_writer_password"));
        assertEquals(1,result.owners());assertEquals(102,result.work());assertEquals(1,result.events());
        assertEquals(owner,targetJdbc.queryForObject("SELECT id FROM personal_deferred_owners",Long.class));
        assertEquals("team-a",targetJdbc.queryForObject("SELECT tenant_id FROM personal_deferred_work WHERE item_id=?",String.class,item));
        assertEquals(item,targetJdbc.queryForObject("SELECT item_id FROM personal_deferred_work WHERE item_id=?",String.class,item));
        assertEquals(resume,targetJdbc.queryForObject("SELECT resume_on FROM personal_deferred_work WHERE item_id=?",LocalDate.class,item));
        assertEquals(request,targetJdbc.queryForObject("SELECT request_id FROM personal_deferred_events",String.class));
        assertEquals(java.time.LocalDateTime.of(2026,12,13,12,30,40,123456000),targetJdbc.queryForObject("SELECT created_at FROM personal_deferred_events",LocalDateTime.class));
        assertEquals(103,sourceJdbc.queryForObject("SELECT COUNT(*) FROM personal_deferred_work",Integer.class));
        assertThrows(IllegalStateException.class,()->LegacyDeferredMigration.copy(reader,writer,"team-a",expectedSource,expectedTarget));
        assertEquals(1,targetJdbc.queryForObject("SELECT COUNT(*) FROM personal_deferred_events",Integer.class));
        assertThrows(IllegalArgumentException.class,()->LegacyDeferredMigration.copy(reader,source,"team-a",expectedSource,expectedSource));
    }
}
