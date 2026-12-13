package com.yunect.devflow.app;

import static org.junit.jupiter.api.Assertions.*;
import com.yunect.devflow.capacity.internal.CapacitySchemaMigrator;
import com.yunect.devflow.personal.internal.PersonalSchemaMigrator;
import com.yunect.devflow.tenant.internal.TenantSchemaMigrator;
import java.sql.DriverManager;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

@Testcontainers
class LegacySplitInventoryTest {
    @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("legacy_inventory").withUsername("legacy_inventory").withPassword("temporary_test_password");
    @Test void inventoriesWithoutWritesAndRejectsUnmigratedSchema() throws Exception {
        var admin=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword());
        TenantSchemaMigrator.migrate(admin);PersonalSchemaMigrator.migrate(admin);CapacitySchemaMigrator.migrate(admin);
        var jdbc=new JdbcTemplate(admin);
        jdbc.update("INSERT INTO tenant_registry VALUES ('tenant-a','A','ACTIVE',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        jdbc.update("INSERT INTO personal_deferred_owners (issuer,subject_id) VALUES ('issuer','alice'),('issuer','orphan')");
        long owner=jdbc.queryForObject("SELECT id FROM personal_deferred_owners WHERE subject_id='alice'",Long.class);
        jdbc.update("INSERT INTO personal_deferred_work (owner_id,tenant_id,project_id,item_id,created_at) VALUES (?,?,?,?,UTC_TIMESTAMP(6))",owner,"tenant-a","p",UUID.randomUUID().toString());
        jdbc.update("INSERT INTO personal_deferred_events (request_id,owner_id,tenant_id,project_id,item_id,deferred,created_at) VALUES (?,?,?,?,?,TRUE,UTC_TIMESTAMP(6))",UUID.randomUUID().toString(),owner,"tenant-b","p",UUID.randomUUID().toString());
        var plan=UUID.randomUUID().toString();jdbc.update("INSERT INTO capacity_project_plans VALUES (?,?,?,?,?,?,?)",plan,"1".repeat(64),"tenant-a","p","issuer","alice",java.time.LocalDate.of(2026,12,13));
        jdbc.update("INSERT INTO capacity_project_plan_revisions VALUES (?,1,?,8,'note','issuer','alice',UTC_TIMESTAMP(6))",plan,UUID.randomUUID().toString());
        jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) connection->{
            try(var sql=connection.createStatement()){
                sql.execute("SET FOREIGN_KEY_CHECKS=0");
                try {sql.execute("INSERT INTO personal_deferred_work (owner_id,tenant_id,project_id,item_id,created_at) VALUES (999,'tenant-a','p','"+UUID.randomUUID()+"',UTC_TIMESTAMP(6))");}
                finally {sql.execute("SET FOREIGN_KEY_CHECKS=1");}
            }
            return null;
        });
        jdbc.update("INSERT INTO capacity_snapshot_attempts (id,tenant_id,project_id,work_date,attempted_at,outcome,snapshot_id,actor_issuer,actor_subject) VALUES (?,?,?,CURRENT_DATE,UTC_TIMESTAMP(6),'SUCCESS',?,'issuer','alice')",UUID.randomUUID().toString(),"tenant-a","p",UUID.randomUUID().toString());
        try(var root=DriverManager.getConnection(DB.getJdbcUrl(),"root","temporary_test_password");var statement=root.createStatement()){
            statement.execute("CREATE USER 'legacy_reader'@'%' IDENTIFIED BY 'temporary_reader_password'");
            statement.execute("GRANT SELECT ON legacy_inventory.* TO 'legacy_reader'@'%'");
        }
        var reader=new DriverManagerDataSource(DB.getJdbcUrl(),"legacy_reader","temporary_reader_password");
        var result=LegacySplitInventory.inspect(reader);
        assertEquals("legacy_inventory",result.sourceDatabase());
        assertEquals(2,result.tenantSource().get("personal_deferred_owners"));
        assertEquals(2,result.tenantSource().get("personal_deferred_work"));
        assertEquals(2,result.tenants().get("tenant-a").get("deferred_work"));
        assertEquals(2,result.tenants().get("tenant-a").get("deferred_owners"));
        assertEquals(1,result.tenants().get("tenant-b").get("deferred_events"));
        assertEquals(1,result.tenants().get("tenant-a").get("capacity_plan_revisions"));
        assertEquals(1,result.unassigned().get("unregistered_tenant:tenant-b"));
        assertEquals(1,result.unassigned().get("deferred_owners_without_events_or_work"));
        assertEquals(0,result.unassigned().get("orphan_plan_revisions"));
        assertEquals(1,result.unassigned().get("orphan_deferred_work"));
        assertEquals(1,result.unassigned().get("snapshot_attempts_with_missing_or_foreign_snapshot"));
        assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM personal_deferred_owners",Integer.class));
        assertThrows(org.springframework.dao.DataAccessException.class,()->new JdbcTemplate(reader).update("DELETE FROM personal_deferred_owners"));
        try(var root=DriverManager.getConnection(DB.getJdbcUrl(),"root","temporary_test_password");var statement=root.createStatement()){statement.execute("CREATE DATABASE legacy_empty");}
        var empty=new DriverManagerDataSource(DB.getJdbcUrl().replace("/legacy_inventory","/legacy_empty"),"root","temporary_test_password");
        assertThrows(RuntimeException.class,()->LegacySplitInventory.inspect(empty));
        assertEquals(0,new JdbcTemplate(empty).queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()",Integer.class));
    }
}
