package com.yunect.devflow.app;

import com.yunect.devflow.security.api.TenantId;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.sql.DriverManager;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Testcontainers
class TenantModuleSchemaMigrationTest {
    private static final String PASSWORD="migration_test_password";
    @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("migration_control").withUsername("control_user").withPassword(PASSWORD);

    @Test void migratesOnlyEachConfiguredTenantAndModuleAndCanBeRepeated() throws Exception {
        for(String schema:new String[]{"migration_a_req","migration_b_req","migration_a_work"}) {
            try(var connection=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var statement=connection.createStatement()) {
                statement.execute("CREATE DATABASE `"+schema+"`");statement.execute("CREATE USER '"+schema+"'@'%' IDENTIFIED BY '"+PASSWORD+"'");statement.execute("GRANT ALL ON `"+schema+"`.* TO '"+schema+"'@'%'");
            }
        }
        var a=new TenantId("tenant-a");var b=new TenantId("tenant-b");
        var aReq=source("migration_a_req");var bReq=source("migration_b_req");var aWork=source("migration_a_work");
        var text=new ByteArrayOutputStream();var output=new PrintStream(text,true,java.nio.charset.StandardCharsets.UTF_8);
        var env=new org.springframework.mock.env.MockEnvironment().withProperty("devflow.data-isolation.mode","tenant-module").withProperty("devflow.migration.max-connections","3");
        String[][] specs={{"tenant-a","requirement","migration_a_req"},{"tenant-b","requirement","migration_b_req"},{"tenant-a","work-item","migration_a_work"}};
        env.withProperty("devflow.migration.verify-runtime-targets","true").withProperty("devflow.data-isolation.max-connections","3");
        for(int i=0;i<specs.length;i++){
            try(var connection=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var statement=connection.createStatement()) {
                statement.execute("CREATE USER 'runtime_"+i+"'@'%' IDENTIFIED BY '"+PASSWORD+"'");
                statement.execute("GRANT SELECT ON `"+specs[i][2]+"`.* TO 'runtime_"+i+"'@'%'");
            }
            String prefix="devflow.migration.resources["+i+"].",runtime="devflow.data-isolation.resources["+i+"].";
            env.withProperty(prefix+"tenant",specs[i][0]).withProperty(prefix+"module",specs[i][1]).withProperty(prefix+"url",DB.getJdbcUrl().replace("/migration_control","/"+specs[i][2])).withProperty(prefix+"username",specs[i][2]).withProperty(prefix+"password",PASSWORD).withProperty(prefix+"max-pool-size","1");
            env.withProperty(runtime+"tenant",specs[i][0]).withProperty(runtime+"module",specs[i][1]).withProperty(runtime+"url",DB.getJdbcUrl().replace("/migration_control","/"+specs[i][2])).withProperty(runtime+"username","runtime_"+i).withProperty(runtime+"password",PASSWORD).withProperty(runtime+"max-pool-size","1");
        }
        try(var connection=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var statement=connection.createStatement()) {
            statement.execute("CREATE DATABASE `wrong_target`");
            statement.execute("GRANT SELECT ON `wrong_target`.* TO 'runtime_0'@'%'");
        }
        env.withProperty("devflow.data-isolation.resources[0].url",DB.getJdbcUrl().replace("/migration_control","/wrong_target"));
        assertThrows(IllegalStateException.class,()->TenantModuleSchemaMigration.run(env,output));
        assertEquals(0,table(aReq,"requirement_heads"));
        assertEquals(0,table(aWork,"work_items"));
        env.withProperty("devflow.data-isolation.resources[0].url",DB.getJdbcUrl().replace("/migration_control","/migration_a_req"));
        TenantModuleSchemaMigration.run(env,output);TenantModuleSchemaMigration.run(env,output);
        assertEquals(1,table(aReq,"requirement_heads"));assertEquals(1,table(bReq,"requirement_heads"));assertEquals(0,table(aWork,"requirement_heads"));
        assertEquals(1,table(aWork,"work_items"));assertEquals(0,table(aReq,"work_items"));assertFalse(text.toString(java.nio.charset.StandardCharsets.UTF_8).contains(PASSWORD));
    }
    @Test void rejectsUnknownModuleBeforeApplyingAnyMigration() {
        var ds=mock(javax.sql.DataSource.class);var other=mock(javax.sql.DataSource.class);
        var resources=new TenantModuleDataSources(Map.of(new TenantModuleDataSources.Key(new TenantId("a"),"requirement"),ds,new TenantModuleDataSources.Key(new TenantId("z"),"unknown"),other));
        assertThrows(IllegalArgumentException.class,()->TenantModuleSchemaMigration.migrate(resources,System.out));verifyNoInteractions(ds,other);
    }
    private static DriverManagerDataSource source(String schema){return new DriverManagerDataSource(DB.getJdbcUrl().replace("/migration_control","/"+schema),schema,PASSWORD);}
    private static int table(DriverManagerDataSource source,String name){return new JdbcTemplate(source).queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name=?",Integer.class,name);}
}
