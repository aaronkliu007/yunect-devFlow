package com.yunect.devflow.attachment.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.file.FileUpload;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class WorkItemAttachmentServiceTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("work_attachment").withUsername("work_attachment").withPassword("test_password");
 @TempDir Path root;
 @Test void uploadReadDeleteAreScopedAndIdempotent() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var workItem=UUID.randomUUID();
  var owner=new SubjectRef("iss","owner",true);var viewer=new SubjectRef("iss","viewer",true);var actor=new TrustedRequestContext(owner,tenant,"r");var other=new TrustedRequestContext(viewer,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());
  access.grant(owner,project,Set.of(ProjectAction.VIEW,ProjectAction.UPDATE_WORK_ITEM));access.grant(viewer,project,Set.of(ProjectAction.VIEW));
  var service=new WorkItemAttachmentService(ds,root,1024,access,(a,p,id)->{if(!p.equals(project)||!id.equals(workItem))throw new IllegalArgumentException("work item unavailable");});
  var id=UUID.randomUUID();var upload=FileUpload.fromBytes("notes.txt","text/plain","hello".getBytes(StandardCharsets.UTF_8));
  assertEquals(id,service.upload(actor,project,id,workItem,upload));assertEquals(id,service.upload(actor,project,id,workItem,upload));assertEquals(1,service.list(other,project,workItem,null,20).items().size());assertFalse(service.list(other,project,workItem,null,20).items().getFirst().canDelete());
  try(var stream=service.open(other,project,id).content()){assertEquals("hello",new String(stream.readAllBytes(),StandardCharsets.UTF_8));}
  assertThrows(ProjectAccessDeniedException.class,()->service.upload(other,project,UUID.randomUUID(),workItem,upload));assertThrows(ProjectAccessDeniedException.class,()->service.open(actor,new ProjectRef(tenant,"other"),id));assertThrows(RuntimeException.class,()->service.list(actor,project,UUID.randomUUID(),null,20));
  var request=UUID.randomUUID();assertThrows(ProjectAccessDeniedException.class,()->service.delete(other,project,id,request));service.delete(actor,project,id,request);service.delete(actor,project,id,request);assertTrue(service.list(actor,project,workItem,null,20).items().isEmpty());assertThrows(RuntimeException.class,()->service.open(other,project,id));
 }
 @Test void concurrentRetryAndManagementDeletionPreserveOneRecord() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());var tenant=new TenantId("parallel");var project=new ProjectRef(tenant,"p");var item=UUID.randomUUID();var owner=new SubjectRef("iss","owner",true);var manager=new SubjectRef("iss","manager",true);var actor=new TrustedRequestContext(owner,tenant,"r");var admin=new TrustedRequestContext(manager,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(owner,project,Set.of(ProjectAction.VIEW,ProjectAction.UPDATE_WORK_ITEM));access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.UPDATE_WORK_ITEM,ProjectAction.MANAGE_PROJECT));
  var service=new WorkItemAttachmentService(ds,root,1024,access,(a,p,id)->{});var id=UUID.randomUUID();var upload=FileUpload.fromBytes("notes.txt","text/plain","hello".getBytes(StandardCharsets.UTF_8));var gate=new java.util.concurrent.CountDownLatch(1);var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
  try{var a=pool.submit(()->{gate.await();return service.upload(actor,project,id,item,upload);});var b=pool.submit(()->{gate.await();return service.upload(actor,project,id,item,upload);});gate.countDown();assertEquals(id,a.get());assertEquals(id,b.get());assertEquals(1,service.list(actor,project,item,null,20).items().size());assertTrue(service.list(admin,project,item,null,20).items().getFirst().canDelete());var request=UUID.randomUUID();service.delete(admin,project,id,request);service.delete(admin,project,id,request);assertTrue(service.list(actor,project,item,null,20).items().isEmpty());}finally{pool.shutdownNow();}
 }
 @Test void pendingUploadCanOnlyBeRecoveredOrCancelledByItsOwner(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());var tenant=new TenantId("pending");var project=new ProjectRef(tenant,"p");var item=UUID.randomUUID();var owner=new SubjectRef("iss","owner",true);var other=new SubjectRef("iss","other",true);var actor=new TrustedRequestContext(owner,tenant,"r");var outsider=new TrustedRequestContext(other,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(owner,project,Set.of(ProjectAction.VIEW,ProjectAction.UPDATE_WORK_ITEM));access.grant(other,project,Set.of(ProjectAction.VIEW,ProjectAction.UPDATE_WORK_ITEM));var service=new WorkItemAttachmentService(ds,root,1024,access,(a,p,id)->{});var id=UUID.randomUUID();
  var invalid=FileUpload.fromBytes("notes.txt","text/plain",new byte[]{0,1,2});assertThrows(RuntimeException.class,()->service.upload(actor,project,id,item,invalid));assertEquals(id,service.pending(actor,project,item).items().getFirst().id());assertTrue(service.pending(outsider,project,item).items().isEmpty());assertThrows(ProjectAccessDeniedException.class,()->service.cancelPending(outsider,project,id));service.cancelPending(actor,project,id);service.cancelPending(actor,project,id);assertTrue(service.pending(actor,project,item).items().isEmpty());assertThrows(RuntimeException.class,()->service.upload(actor,project,id,item,invalid));
 }
}
