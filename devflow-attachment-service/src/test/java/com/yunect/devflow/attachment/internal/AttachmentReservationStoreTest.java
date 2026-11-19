package com.yunect.devflow.attachment.internal;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.junit.jupiter.api.io.TempDir;
import org.yunect.foundation.file.FileUpload;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class AttachmentReservationStoreTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("attachment_test").withUsername("attachment_test").withPassword("test_password");
 @TempDir Path root;
 @Test void reservesIdempotentlyAndScopesRecoveryToProjectAndOriginalPayload(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());AttachmentSchemaMigrator.migrate(ds);var db=new AttachmentReservationStore(ds);
  var project=new ProjectRef(new TenantId("t"),"p");var other=new ProjectRef(new TenantId("t"),"q");var id=UUID.randomUUID();var requirement=UUID.randomUUID();String sha="a".repeat(64);
  var row=db.reserve(project,id,requirement,2,"notes.txt","text/plain",5,sha,"iss","user");assertEquals("PENDING",row.status());assertEquals(row,db.reserve(project,id,requirement,2,"notes.txt","text/plain",5,sha,"iss","user"));
  assertThrows(RuntimeException.class,()->db.reserve(other,id,requirement,2,"notes.txt","text/plain",5,sha,"iss","user"));assertThrows(RuntimeException.class,()->db.reserve(project,id,requirement,2,"notes.txt","text/plain",5,"b".repeat(64),"iss","user"));assertThrows(RuntimeException.class,()->db.reserve(project,id,requirement,2,"notes.txt","text/plain",5,sha,"iss","other"));
 }
 @Test void confirmsOnlyMatchingFileReferencesAndDoesNotReplaceReadyFiles(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());AttachmentSchemaMigrator.migrate(ds);var db=new AttachmentReservationStore(ds);var files=new ScopedFileStorage(root,1024);var project=new ProjectRef(new TenantId("ready"),"p");var id=UUID.randomUUID();var requirement=UUID.randomUUID();var upload=FileUpload.fromBytes("notes.txt","text/plain","hello".getBytes(java.nio.charset.StandardCharsets.UTF_8));var ref=files.store(project,id,upload);
  String sha="2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824";db.reserve(project,id,requirement,1,"notes.txt","text/plain",5,sha,"iss","owner");assertThrows(RuntimeException.class,()->db.readyReference(project,id));assertThrows(RuntimeException.class,()->db.confirm(project,id,ref,"a".repeat(64)));assertEquals("READY",db.confirm(project,id,ref,sha).status());assertEquals("READY",db.confirm(project,id,ref,sha).status());assertEquals(ref,db.readyReference(project,id));assertThrows(RuntimeException.class,()->db.readyReference(new ProjectRef(new TenantId("ready"),"other"),id));
  var different=files.store(project,id,upload);assertThrows(RuntimeException.class,()->db.confirm(project,id,different,sha));assertThrows(RuntimeException.class,()->db.confirm(new ProjectRef(new TenantId("ready"),"other"),id,ref,sha));
 }
 @Test void serializesConcurrentProcessingOfTheSameUpload() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());AttachmentSchemaMigrator.migrate(ds);var db=new AttachmentReservationStore(ds);var project=new ProjectRef(new TenantId("lock"),"p");var id=UUID.randomUUID();db.reserve(project,id,UUID.randomUUID(),1,"notes.txt","text/plain",5,"a".repeat(64),"iss","owner");
  var entered=new CountDownLatch(1);var release=new CountDownLatch(1);var executor=Executors.newFixedThreadPool(2);
  try{var first=executor.submit(()->db.withLock(project,id,row->{entered.countDown();try{if(!release.await(5,TimeUnit.SECONDS))throw new IllegalStateException("timeout");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}return row.status();}));assertTrue(entered.await(5,TimeUnit.SECONDS));var second=executor.submit(()->db.withLock(project,id,row->row.status()));assertThrows(TimeoutException.class,()->second.get(200,TimeUnit.MILLISECONDS));release.countDown();assertEquals("PENDING",first.get(5,TimeUnit.SECONDS));assertEquals("PENDING",second.get(5,TimeUnit.SECONDS));}
  finally{release.countDown();executor.shutdownNow();}
 }
}
