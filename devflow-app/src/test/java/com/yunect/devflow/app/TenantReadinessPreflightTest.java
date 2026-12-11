package com.yunect.devflow.app;

import com.yunect.devflow.project.internal.ProjectSchemaMigrator;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.sql.DriverManager;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class TenantReadinessPreflightTest {
 private static final String PASSWORD="test_password";
 @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("readiness_control").withUsername("readiness_control").withPassword(PASSWORD);
 @Test void verifiesCoverageAndMigrationsWithoutMutatingData() throws Exception {
  ControlSchemaMigration.run(Map.of("DEVFLOW_DATA_ISOLATION_MODE","tenant-module","SPRING_DATASOURCE_URL",DB.getJdbcUrl(),"SPRING_DATASOURCE_USERNAME",DB.getUsername(),"SPRING_DATASOURCE_PASSWORD",PASSWORD));
  var control=new JdbcTemplate(new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),PASSWORD));
  control.update("INSERT INTO tenant_registry VALUES ('team','Team','ACTIVE',CURRENT_TIMESTAMP(6),CURRENT_TIMESTAMP(6))");
  try(var c=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var sql=c.createStatement()){
   sql.execute("CREATE DATABASE readiness_project");sql.execute("CREATE USER 'readiness_runtime'@'%' IDENTIFIED BY '"+PASSWORD+"'");sql.execute("GRANT SELECT ON readiness_project.* TO 'readiness_runtime'@'%'");
  }
  var url=DB.getJdbcUrl().replace("/readiness_control","/readiness_project");
  var env=new MockEnvironment().withProperty("devflow.data-isolation.mode","tenant-module").withProperty("spring.datasource.url",DB.getJdbcUrl()).withProperty("spring.datasource.username",DB.getUsername()).withProperty("spring.datasource.password",PASSWORD)
   .withProperty("devflow.modules.work-item.enabled","false").withProperty("devflow.local-auth.enabled","true")
   .withProperty("devflow.data-isolation.max-connections","1").withProperty("devflow.data-isolation.resources[0].tenant","team").withProperty("devflow.data-isolation.resources[0].module","project")
   .withProperty("devflow.data-isolation.resources[0].url",url).withProperty("devflow.data-isolation.resources[0].username","readiness_runtime").withProperty("devflow.data-isolation.resources[0].password",PASSWORD).withProperty("devflow.data-isolation.resources[0].max-pool-size","1");
  control.update("UPDATE tenant_registry SET status='SUSPENDED' WHERE tenant_id='team'");
  assertThrows(IllegalStateException.class,()->TenantReadinessPreflight.run(env,new PrintStream(new ByteArrayOutputStream())));
  control.update("UPDATE tenant_registry SET status='ACTIVE' WHERE tenant_id='team'");
  var output=new ByteArrayOutputStream();assertThrows(IllegalStateException.class,()->TenantReadinessPreflight.run(env,new PrintStream(output)));assertEquals("",output.toString());
  ProjectSchemaMigrator.migrate(new DriverManagerDataSource(url,"root",PASSWORD));
  TenantReadinessPreflight.run(env,new PrintStream(output));assertTrue(output.toString().contains("active tenants=1"));assertTrue(output.toString().contains("tenant=team module=project"));assertFalse(output.toString().contains(PASSWORD));assertFalse(output.toString().contains(url));
  control.update("INSERT INTO tenant_registry VALUES ('missing','Missing','ACTIVE',CURRENT_TIMESTAMP(6),CURRENT_TIMESTAMP(6))");
  var rejected=new ByteArrayOutputStream();assertThrows(IllegalStateException.class,()->TenantReadinessPreflight.run(env,new PrintStream(rejected)));assertEquals("",rejected.toString());
  assertEquals(2,control.queryForObject("SELECT COUNT(*) FROM tenant_registry",Integer.class));
 }
}
