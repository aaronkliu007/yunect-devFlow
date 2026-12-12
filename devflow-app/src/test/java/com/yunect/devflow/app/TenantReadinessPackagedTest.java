package com.yunect.devflow.app;

import com.yunect.devflow.project.internal.ProjectSchemaMigrator;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@EnabledIfSystemProperty(named="devflow.packaged-commands-test",matches="true")
class TenantReadinessPackagedTest {
 private static final String PASSWORD="temporary_packaged_test_password";
 @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("readiness_control").withUsername("readiness_control").withPassword(PASSWORD);
 @Test void packagedReadinessLoadsConfigurationAndRejectsMissingResources(@TempDir Path dir)throws Exception {
  ControlSchemaMigration.run(Map.of("DEVFLOW_DATA_ISOLATION_MODE","tenant-module","SPRING_DATASOURCE_URL",DB.getJdbcUrl(),"SPRING_DATASOURCE_USERNAME",DB.getUsername(),"SPRING_DATASOURCE_PASSWORD",PASSWORD));
  var control=new JdbcTemplate(new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),PASSWORD));
  control.update("INSERT INTO tenant_registry VALUES ('team','Team','ACTIVE',CURRENT_TIMESTAMP(6),CURRENT_TIMESTAMP(6))");
  try(var c=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var stmt=c.createStatement()) {
   stmt.execute("CREATE DATABASE readiness_project");stmt.execute("CREATE USER 'readiness_runtime'@'%' IDENTIFIED BY '"+PASSWORD+"'");stmt.execute("GRANT SELECT ON readiness_project.* TO 'readiness_runtime'@'%'");
  }
  var url=DB.getJdbcUrl().replace("/readiness_control","/readiness_project");ProjectSchemaMigrator.migrate(new DriverManagerDataSource(url,"root",PASSWORD));
  var config="""
    spring:
      datasource:
        url: '%s'
        username: readiness_control
        password: '%s'
    devflow:
      local-auth:
        enabled: true
      modules:
        work-item:
          enabled: false
      data-isolation:
        mode: tenant-module
        max-connections: 1
        resources:
          - tenant: team
            module: project
            url: '%s'
            username: readiness_runtime
            password: '%s'
            max-pool-size: 1
    """.formatted(DB.getJdbcUrl(),PASSWORD,url,PASSWORD);
  Files.writeString(dir.resolve("application.yml"),config);
  var jar=Path.of("target","devflow-app-1.0.0-SNAPSHOT.jar").toAbsolutePath();assertTrue(Files.isRegularFile(jar));
  var success=run(jar,dir);assertEquals(0,success.exitCode(),success.output());assertTrue(success.output().contains("active tenants=1"));assertTrue(success.output().contains("tenant=team module=project"));assertFalse(success.output().contains(PASSWORD));assertTrue(success.output().lines().filter(line->line.startsWith("checked tenant=")).noneMatch(line->line.contains(url)));
  var audit=run(jar,dir,"--devflow-audit-read-isolation");assertEquals(0,audit.exitCode(),audit.output());assertTrue(audit.output().contains("Read isolation audit passed"));assertFalse(audit.output().contains(PASSWORD));
  var writeAudit=run(jar,dir,"--devflow-audit-write-isolation");assertEquals(0,writeAudit.exitCode(),writeAudit.output());assertTrue(writeAudit.output().contains("Write isolation audit passed"));assertFalse(writeAudit.output().contains(PASSWORD));
  var combined=run(jar,dir,"--devflow-check-isolation");assertEquals(0,combined.exitCode(),combined.output());assertTrue(combined.output().contains("Read-only tenant readiness check passed"));assertTrue(combined.output().contains("Read isolation audit passed"));assertTrue(combined.output().contains("Write isolation audit passed"));assertTrue(combined.output().contains("do not establish pilot or production readiness"));assertFalse(combined.output().contains(PASSWORD));
  try(var c=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var stmt=c.createStatement()){stmt.execute("GRANT DELETE ON readiness_control.tenant_registry TO 'readiness_runtime'@'%'");}
  var unsafeWrite=run(jar,dir,"--devflow-audit-write-isolation");assertNotEquals(0,unsafeWrite.exitCode());assertTrue(unsafeWrite.output().contains("cross-resource write allowed"));assertFalse(unsafeWrite.output().contains("Write isolation audit passed"));assertFalse(unsafeWrite.output().contains(PASSWORD));
  var combinedUnsafeWrite=run(jar,dir,"--devflow-check-isolation");assertNotEquals(0,combinedUnsafeWrite.exitCode());assertTrue(combinedUnsafeWrite.output().contains("cross-resource write allowed"));assertFalse(combinedUnsafeWrite.output().contains("Isolation checks completed"));assertFalse(combinedUnsafeWrite.output().contains(PASSWORD));
  try(var c=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var stmt=c.createStatement()){stmt.execute("REVOKE DELETE ON readiness_control.tenant_registry FROM 'readiness_runtime'@'%'");}
  try(var c=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var stmt=c.createStatement()){stmt.execute("GRANT SELECT ON readiness_control.* TO 'readiness_runtime'@'%'");}
  var unsafe=run(jar,dir,"--devflow-audit-read-isolation");assertNotEquals(0,unsafe.exitCode());assertTrue(unsafe.output().contains("cross-resource read allowed"));assertFalse(unsafe.output().contains("Read isolation audit passed"));assertFalse(unsafe.output().contains(PASSWORD));
  var combinedUnsafeRead=run(jar,dir,"--devflow-check-isolation");assertNotEquals(0,combinedUnsafeRead.exitCode());assertTrue(combinedUnsafeRead.output().contains("cross-resource read allowed"));assertFalse(combinedUnsafeRead.output().contains("Isolation checks completed"));assertFalse(combinedUnsafeRead.output().contains(PASSWORD));
  try(var c=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var stmt=c.createStatement()){stmt.execute("REVOKE SELECT ON readiness_control.* FROM 'readiness_runtime'@'%'");}
  control.update("INSERT INTO tenant_registry VALUES ('missing','Missing','ACTIVE',CURRENT_TIMESTAMP(6),CURRENT_TIMESTAMP(6))");
  var failed=run(jar,dir);assertNotEquals(0,failed.exitCode());assertTrue(failed.output().contains("active tenant resource missing"));assertFalse(failed.output().contains("Read-only tenant readiness check passed"));assertFalse(failed.output().contains(PASSWORD));
  var combinedMissing=run(jar,dir,"--devflow-check-isolation");assertNotEquals(0,combinedMissing.exitCode());assertTrue(combinedMissing.output().contains("active tenant resource missing"));assertFalse(combinedMissing.output().contains("Isolation checks completed"));assertFalse(combinedMissing.output().contains(PASSWORD));
  var incompleteAudit=run(jar,dir,"--devflow-audit-read-isolation");assertNotEquals(0,incompleteAudit.exitCode());assertTrue(incompleteAudit.output().contains("active tenant resource missing"));assertFalse(incompleteAudit.output().contains("Read isolation audit passed"));assertFalse(incompleteAudit.output().contains(PASSWORD));
 }
 private record Result(int exitCode,String output){}
 private static Result run(Path jar,Path dir)throws Exception {return run(jar,dir,"--devflow-check-readiness");}
 private static Result run(Path jar,Path dir,String command)throws Exception {
  var java=Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win")?"java.exe":"java");
  var log=dir.resolve("readiness.log");var builder=new ProcessBuilder(java.toString(),"-Dspring.config.location="+dir.toUri(),"-jar",jar.toString(),command).redirectErrorStream(true).redirectOutput(log.toFile());
  builder.environment().keySet().removeIf(k->{var key=k.toUpperCase(Locale.ROOT);return key.startsWith("DEVFLOW_")||key.startsWith("SPRING_")||key.equals("JAVA_TOOL_OPTIONS");});
  var process=builder.start();try{assertTrue(process.waitFor(60,TimeUnit.SECONDS),"readiness command timed out");return new Result(process.exitValue(),Files.readString(log,StandardCharsets.UTF_8));}finally{if(process.isAlive())process.destroyForcibly();}
 }
}
