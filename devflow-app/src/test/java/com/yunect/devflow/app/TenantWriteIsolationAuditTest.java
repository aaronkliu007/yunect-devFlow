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

@Testcontainers class TenantWriteIsolationAuditTest {
 private static final String PASSWORD="temporary_audit_password";
 @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("audit_control").withUsername("audit_control").withPassword(PASSWORD);
 private DriverManagerDataSource source(String db,String user){return new DriverManagerDataSource(DB.getJdbcUrl().replace("/audit_control","/"+db),user,PASSWORD);}
 @Test void detectsWriteOnlyAndColumnGrantsWithoutChangingRows() throws Exception {
  try(var c=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var s=c.createStatement()){
   for(var db:java.util.List.of("audit_a","audit_b")){s.execute("CREATE DATABASE `"+db+"`");s.execute("CREATE TABLE `"+db+"`.items (id INT PRIMARY KEY, name VARCHAR(20) NOT NULL, derived INT GENERATED ALWAYS AS (id+1) VIRTUAL)");s.execute("INSERT INTO `"+db+"`.items (id,name) VALUES (1,'original')");s.execute("CREATE USER '"+db+"'@'%' IDENTIFIED BY '"+PASSWORD+"'");s.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON `"+db+"`.items TO '"+db+"'@'%'");}
   s.execute("CREATE TABLE audit_a.other_module (id INT PRIMARY KEY)");s.execute("CREATE USER 'audit_aux'@'%' IDENTIFIED BY '"+PASSWORD+"'");s.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON audit_a.other_module TO 'audit_aux'@'%'");
   s.execute("CREATE TABLE audit_control.accounts (id INT PRIMARY KEY)");s.execute("INSERT INTO audit_control.accounts VALUES (1)");
   s.execute("CREATE VIEW audit_b.item_view AS SELECT id,name FROM audit_b.items");
   s.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON audit_b.item_view TO 'audit_b'@'%'");
  }
  var a=new TenantModuleDataSources.Key(new TenantId("team-a"),"project");var b=new TenantModuleDataSources.Key(new TenantId("team-b"),"work-item");var aux=new TenantModuleDataSources.Key(new TenantId("team-a"),"work-item");var sources=Map.of(a,source("audit_a","audit_a"),b,source("audit_b","audit_b"),aux,source("audit_a","audit_aux"));var control=source("audit_control","audit_control");var out=new ByteArrayOutputStream();
  TenantWriteIsolationAudit.audit(control,sources,new PrintStream(out));assertTrue(out.toString().contains("Write isolation audit passed"));
  try(var c=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var s=c.createStatement()){s.execute("CREATE TABLE audit_b.hidden_from_owner (id INT PRIMARY KEY, name VARCHAR(20))");}
  for(var grant:java.util.List.of("INSERT (id)","UPDATE (name)","DELETE")){
   try(var c=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var s=c.createStatement()){s.execute("GRANT "+grant+" ON audit_b.hidden_from_owner TO 'audit_a'@'%'");}
   out.reset();var failure=assertThrows(IllegalStateException.class,()->TenantWriteIsolationAudit.audit(control,sources,new PrintStream(out)));
   assertTrue(failure.getMessage().contains("cross-resource write allowed"),failure.toString());assertTrue(failure.getMessage().contains("hidden_from_owner"),failure.toString());
   try(var c=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var s=c.createStatement()){s.execute("REVOKE "+grant+" ON audit_b.hidden_from_owner FROM 'audit_a'@'%'");}
  }
  try(var c=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var s=c.createStatement()){
   s.execute("CREATE VIEW audit_b.hidden_view AS SELECT id,name FROM audit_b.items");
   s.execute("GRANT UPDATE (name) ON audit_b.hidden_view TO 'audit_a'@'%'");
  }
  out.reset();var hiddenViewFailure=assertThrows(IllegalStateException.class,()->TenantWriteIsolationAudit.audit(control,sources,new PrintStream(out)));
  assertTrue(hiddenViewFailure.getMessage().contains("hidden_view"),hiddenViewFailure.toString());
  try(var c=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var s=c.createStatement()){s.execute("REVOKE UPDATE (name) ON audit_b.hidden_view FROM 'audit_a'@'%'");}
  for(var grant:java.util.List.of("INSERT (id)","UPDATE (name)","DELETE")){
   try(var c=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var s=c.createStatement()){s.execute("GRANT "+grant+" ON audit_b.items TO 'audit_a'@'%'");}
   try(var c=source("audit_a","audit_a").getConnection();var s=c.createStatement()){var denied=assertThrows(java.sql.SQLException.class,()->s.executeQuery("SELECT * FROM audit_b.items"));assertEquals(1142,denied.getErrorCode());}
   out.reset();var failure=assertThrows(IllegalStateException.class,()->TenantWriteIsolationAudit.audit(control,sources,new PrintStream(out)));
   assertTrue(failure.getMessage().contains("cross-resource write allowed"));assertTrue(failure.getMessage().contains(grant.split(" ")[0]));assertFalse(out.toString().contains(PASSWORD));
   try(var c=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var s=c.createStatement()){s.execute("REVOKE "+grant+" ON audit_b.items FROM 'audit_a'@'%'");}
  }
  try(var c=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var s=c.createStatement()){s.execute("GRANT UPDATE (name) ON audit_b.item_view TO 'audit_a'@'%'");}
  var columnViewFailure=assertThrows(IllegalStateException.class,()->TenantWriteIsolationAudit.audit(control,sources,new PrintStream(out)));
  assertTrue(columnViewFailure.getMessage().contains("item_view"),columnViewFailure.toString());
  try(var c=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var s=c.createStatement()){s.execute("REVOKE UPDATE (name) ON audit_b.item_view FROM 'audit_a'@'%'");s.execute("GRANT SELECT, UPDATE ON audit_b.item_view TO 'audit_a'@'%'");}
  try(var c=source("audit_a","audit_a").getConnection();var s=c.createStatement()){c.setAutoCommit(false);assertEquals(1,s.executeUpdate("UPDATE audit_b.item_view SET name='temporary' WHERE id=1"));c.rollback();}
  out.reset();var viewFailure=assertThrows(IllegalStateException.class,()->TenantWriteIsolationAudit.audit(control,sources,new PrintStream(out)));
  assertTrue(viewFailure.getMessage().contains("item_view"),viewFailure.toString());assertTrue(viewFailure.getMessage().contains("UPDATE"),viewFailure.toString());
  try(var c=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var s=c.createStatement()){s.execute("REVOKE SELECT, UPDATE ON audit_b.item_view FROM 'audit_a'@'%'");}
  TenantWriteIsolationAudit.audit(control,sources,new PrintStream(out));
  try(var c=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var s=c.createStatement();var rows=s.executeQuery("SELECT COUNT(*) FROM audit_b.hidden_from_owner")){assertTrue(rows.next());assertEquals(0,rows.getInt(1));}
  try(var c=DriverManager.getConnection(DB.getJdbcUrl(),"root",PASSWORD);var s=c.createStatement();var rows=s.executeQuery("SELECT id,name FROM audit_b.items")){assertTrue(rows.next());assertEquals(1,rows.getInt(1));assertEquals("original",rows.getString(2));assertFalse(rows.next());}
 }
}
