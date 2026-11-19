package com.yunect.devflow.attachment.internal;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class AttachmentReservationStoreTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("attachment_test").withUsername("attachment_test").withPassword("test_password");
 @Test void reservesIdempotentlyAndScopesRecoveryToProjectAndOriginalPayload(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());AttachmentSchemaMigrator.migrate(ds);var db=new AttachmentReservationStore(ds);
  var project=new ProjectRef(new TenantId("t"),"p");var other=new ProjectRef(new TenantId("t"),"q");var id=UUID.randomUUID();var requirement=UUID.randomUUID();String sha="a".repeat(64);
  var row=db.reserve(project,id,requirement,2,"notes.txt","text/plain",5,sha,"iss","user");assertEquals("PENDING",row.status());assertEquals(row,db.reserve(project,id,requirement,2,"notes.txt","text/plain",5,sha,"iss","user"));
  assertThrows(RuntimeException.class,()->db.reserve(other,id,requirement,2,"notes.txt","text/plain",5,sha,"iss","user"));assertThrows(RuntimeException.class,()->db.reserve(project,id,requirement,2,"notes.txt","text/plain",5,"b".repeat(64),"iss","user"));assertThrows(RuntimeException.class,()->db.reserve(project,id,requirement,2,"notes.txt","text/plain",5,sha,"iss","other"));
 }
}
