package com.yunect.devflow.app;

import com.yunect.devflow.security.api.TenantId;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.sql.DriverManager;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class TenantReadIsolationAuditTest {
 private static final String PASSWORD="temporary_audit_password";
 @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("audit_control").withUsername("audit_control").withPassword(PASSWORD);
 private DriverManagerDataSource source(String db,String user){return new DriverManagerDataSource(DB.getJdbcUrl().replace("/audit_control","/"+db),user,PASSWORD);}
 @Test void rejectsCrossResourceReadAndSucceedsAfterRevokeWithoutChangingData() throws Exception {
  try(var connection=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var sql=connection.createStatement()){
   for(var db:java.util.List.of("audit_a","audit_b")){sql.execute("CREATE DATABASE `"+db+"`");sql.execute("CREATE TABLE `"+db+"`.items (id INT PRIMARY KEY, private_note VARCHAR(100))");sql.execute("INSERT INTO `"+db+"`.items (id,private_note) VALUES (1,'private')");sql.execute("CREATE USER '"+db+"'@'%' IDENTIFIED BY '"+PASSWORD+"'");sql.execute("GRANT SELECT ON `"+db+"`.* TO '"+db+"'@'%'");}
   sql.execute("CREATE TABLE audit_control.accounts (id INT PRIMARY KEY)");sql.execute("INSERT INTO audit_control.accounts VALUES (1)");sql.execute("GRANT SELECT ON audit_b.* TO 'audit_a'@'%'");
   sql.execute("CREATE VIEW audit_b.items_view AS SELECT id FROM audit_b.items");
   sql.execute("CREATE TABLE audit_b.hidden_items (id INT PRIMARY KEY, secret VARCHAR(100))");
   sql.execute("INSERT INTO audit_b.hidden_items VALUES (1,'hidden')");
   sql.execute("REVOKE SELECT ON audit_b.* FROM 'audit_b'@'%'");
   sql.execute("GRANT SELECT ON audit_b.items TO 'audit_b'@'%'");
   sql.execute("GRANT SELECT ON audit_b.items_view TO 'audit_b'@'%'");
  }
  var a=new TenantModuleDataSources.Key(new TenantId("team-a"),"project");var b=new TenantModuleDataSources.Key(new TenantId("team-b"),"work-item");var sources=Map.of(a,source("audit_a","audit_a"),b,source("audit_b","audit_b"));
  var out=new ByteArrayOutputStream();assertThrows(IllegalStateException.class,()->TenantReadIsolationAudit.audit(source("audit_control","audit_control"),sources,new PrintStream(out)));assertFalse(out.toString().contains("audit passed"));assertFalse(out.toString().contains(PASSWORD));
  try(var connection=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var sql=connection.createStatement()){sql.execute("REVOKE SELECT ON audit_b.* FROM 'audit_a'@'%'");}
  try(var connection=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var sql=connection.createStatement()){sql.execute("GRANT SELECT (private_note) ON audit_b.items TO 'audit_a'@'%'");}
  out.reset();var columnFailure=assertThrows(IllegalStateException.class,()->TenantReadIsolationAudit.audit(source("audit_control","audit_control"),sources,new PrintStream(out)));assertTrue(columnFailure.getMessage().contains("items"));
  try(var connection=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var sql=connection.createStatement()){sql.execute("REVOKE SELECT (private_note) ON audit_b.items FROM 'audit_a'@'%'");}
  try(var connection=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var sql=connection.createStatement()){sql.execute("GRANT SELECT ON audit_b.items_view TO 'audit_a'@'%'");}
  out.reset();var viewFailure=assertThrows(IllegalStateException.class,()->TenantReadIsolationAudit.audit(source("audit_control","audit_control"),sources,new PrintStream(out)));assertTrue(viewFailure.getMessage().contains("items_view"));
  try(var connection=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var sql=connection.createStatement()){sql.execute("REVOKE SELECT ON audit_b.items_view FROM 'audit_a'@'%'");}
  try(var connection=source("audit_b","audit_b").getConnection();var sql=connection.createStatement()){assertThrows(java.sql.SQLException.class,()->sql.executeQuery("SELECT * FROM audit_b.hidden_items"));}
  try(var connection=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var sql=connection.createStatement()){sql.execute("GRANT SELECT (secret) ON audit_b.hidden_items TO 'audit_a'@'%'");}
  out.reset();var hiddenFailure=assertThrows(IllegalStateException.class,()->TenantReadIsolationAudit.audit(source("audit_control","audit_control"),sources,new PrintStream(out)));assertTrue(hiddenFailure.getMessage().contains("hidden_items"));
  try(var connection=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var sql=connection.createStatement()){sql.execute("REVOKE SELECT (secret) ON audit_b.hidden_items FROM 'audit_a'@'%'");}
  out.reset();TenantReadIsolationAudit.audit(source("audit_control","audit_control"),sources,new PrintStream(out));assertTrue(out.toString().contains("audit passed"));assertFalse(out.toString().contains(PASSWORD));
  try(var connection=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var sql=connection.createStatement()){
   sql.execute("CREATE TABLE audit_a.aux_only (id INT PRIMARY KEY)");
   sql.execute("CREATE USER 'audit_aux'@'%' IDENTIFIED BY '"+PASSWORD+"'");
   sql.execute("GRANT SELECT ON audit_a.aux_only TO 'audit_aux'@'%'");
   sql.execute("REVOKE SELECT ON audit_a.* FROM 'audit_a'@'%'");
   sql.execute("GRANT SELECT ON audit_a.items TO 'audit_a'@'%'");
  }
  var aux=new TenantModuleDataSources.Key(new TenantId("team-a"),"work-item");
  TenantReadIsolationAudit.audit(source("audit_control","audit_control"),Map.of(a,source("audit_a","audit_a"),b,source("audit_b","audit_b"),aux,source("audit_a","audit_aux")),new PrintStream(out));
  try(var connection=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var sql=connection.createStatement();var rows=sql.executeQuery("SELECT (SELECT COUNT(*) FROM audit_a.items),(SELECT COUNT(*) FROM audit_b.items),(SELECT COUNT(*) FROM audit_control.accounts)")){assertTrue(rows.next());assertEquals(1,rows.getInt(1));assertEquals(1,rows.getInt(2));assertEquals(1,rows.getInt(3));}
 }
}
