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
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class RequirementAttachmentServiceTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("attachment_workflow").withUsername("attachment_test").withPassword("test_password");
 @TempDir Path root;
 @Test void uploadsIdempotentlyAndRechecksProjectAndRequirementAccess() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());var owner=new SubjectRef("iss","owner",true);var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(owner,tenant,"request");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(owner,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));var requirement=UUID.randomUUID();
  var service=new RequirementAttachmentService(ds,root,1024,access,(a,p,id,version)->{if(!id.equals(requirement) || version!=1)throw new IllegalArgumentException("requirement unavailable");});var id=UUID.randomUUID();var upload=FileUpload.fromBytes("notes.txt","text/plain","hello".getBytes(StandardCharsets.UTF_8));
  assertEquals(id,service.upload(actor,project,id,requirement,1,upload));assertEquals(id,service.upload(actor,project,id,requirement,1,upload));assertEquals("notes.txt",service.list(actor,project,requirement,1,null,20).items().getFirst().filename());try(var in=service.download(actor,project,id)){assertEquals("hello",new String(in.readAllBytes(),StandardCharsets.UTF_8));}
  assertThrows(RuntimeException.class,()->service.upload(actor,project,id,requirement,1,FileUpload.fromBytes("notes.txt","text/plain","other".getBytes(StandardCharsets.UTF_8))));assertThrows(ProjectAccessDeniedException.class,()->service.download(actor,new ProjectRef(tenant,"other"),id));access.revoke(owner,project);assertThrows(ProjectAccessDeniedException.class,()->service.download(actor,project,id));assertThrows(ProjectAccessDeniedException.class,()->service.list(actor,project,requirement,1,null,20));
 }
 @Test void recoversPendingUploadAfterFileChangesDuringWrite() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());var owner=new SubjectRef("iss","owner2",true);var tenant=new TenantId("retry");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(owner,tenant,"request");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(owner,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));var requirement=UUID.randomUUID();var service=new RequirementAttachmentService(ds,root,1024,access,(a,p,id,version)->{});var id=UUID.randomUUID();var count=new java.util.concurrent.atomic.AtomicInteger();
  var unstable=new FileUpload("notes.txt","text/plain",5,()->new java.io.ByteArrayInputStream((count.incrementAndGet()<3 ? "hello" : "other").getBytes(StandardCharsets.UTF_8)));assertThrows(RuntimeException.class,()->service.upload(actor,project,id,requirement,1,unstable));
  assertEquals(id,service.pending(actor,project,requirement,1).items().getFirst().id());
  var other=new SubjectRef("iss","other",true);access.grant(other,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));assertTrue(service.pending(new TrustedRequestContext(other,tenant,"other"),project,requirement,1).items().isEmpty());
  var valid=FileUpload.fromBytes("notes.txt","text/plain","hello".getBytes(StandardCharsets.UTF_8));assertEquals(id,service.upload(actor,project,id,requirement,1,valid));try(var in=service.download(actor,project,id)){assertEquals("hello",new String(in.readAllBytes(),StandardCharsets.UTF_8));}
  assertTrue(service.pending(actor,project,requirement,1).items().isEmpty());
 }
 @Test void removesFileWithIdempotentAuditedDeletionAndRejectsUnauthorizedChanges(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());var owner=new SubjectRef("iss","owner3",true);var reader=new SubjectRef("iss","reader3",true);var tenant=new TenantId("delete");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(owner,tenant,"request");var viewer=new TrustedRequestContext(reader,tenant,"request");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(owner,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));access.grant(reader,project,Set.of(ProjectAction.VIEW));var requirement=UUID.randomUUID();var service=new RequirementAttachmentService(ds,root,1024,access,(a,p,id,version)->{});var id=UUID.randomUUID();service.upload(actor,project,id,requirement,1,FileUpload.fromBytes("notes.txt","text/plain","hello".getBytes(StandardCharsets.UTF_8)));var deletion=UUID.randomUUID();
  assertThrows(ProjectAccessDeniedException.class,()->service.delete(viewer,project,id,deletion));service.delete(actor,project,id,deletion);service.delete(actor,project,id,deletion);assertTrue(service.list(actor,project,requirement,1,null,10).items().isEmpty());assertThrows(RuntimeException.class,()->service.download(actor,project,id));assertThrows(RuntimeException.class,()->service.delete(actor,project,id,UUID.randomUUID()));
 }
 @Test void ownerCanAbandonAnUnfinishedUploadWithoutAffectingOtherAttachments(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());var owner=new SubjectRef("iss","owner4",true);var other=new SubjectRef("iss","other4",true);var tenant=new TenantId("cancel");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(owner,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(owner,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));access.grant(other,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));var requirement=UUID.randomUUID();var service=new RequirementAttachmentService(ds,root,1024,access,(a,p,id,v)->{});var id=UUID.randomUUID();var upload=FileUpload.fromBytes("bad.txt","text/plain",new byte[]{0,1,2});
  assertThrows(RuntimeException.class,()->service.upload(actor,project,id,requirement,1,upload));assertThrows(ProjectAccessDeniedException.class,()->service.cancelPending(new TrustedRequestContext(other,tenant,"r"),project,id));service.cancelPending(actor,project,id);service.cancelPending(actor,project,id);assertTrue(service.pending(actor,project,requirement,1).items().isEmpty());assertThrows(RuntimeException.class,()->service.upload(actor,project,id,requirement,1,upload));
 }
 @Test void resumesDeletionAfterFileWasRemovedBeforeDatabaseConfirmation(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());var owner=new SubjectRef("iss","owner5",true);var tenant=new TenantId("delete-retry");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(owner,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(owner,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));var requirement=UUID.randomUUID();var service=new RequirementAttachmentService(ds,root,1024,access,(a,p,id,v)->{});var id=UUID.randomUUID();service.upload(actor,project,id,requirement,1,FileUpload.fromBytes("notes.txt","text/plain","hello".getBytes(StandardCharsets.UTF_8)));var deleteId=UUID.randomUUID();var db=new AttachmentReservationStore(ds);db.withLock(project,id,row->{db.markDeleting(project,id,deleteId,owner.issuer(),owner.subject());return null;});var ref=db.deletingReference(project,id);new ScopedFileStorage(root,1024).delete(project,id,ref);
  assertEquals(deleteId,service.pending(actor,project,requirement,1).items().getFirst().deleteRequestId());service.delete(actor,project,id,deleteId);assertTrue(service.pending(actor,project,requirement,1).items().isEmpty());assertTrue(service.list(actor,project,requirement,1,null,10).items().isEmpty());
 }
 @Test void rejectsAStoredFileIfItsContentsWereModified() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());var owner=new SubjectRef("iss","owner6",true);var tenant=new TenantId("corrupt");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(owner,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(owner,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));var service=new RequirementAttachmentService(ds,root,1024,access,(a,p,id,v)->{});var id=UUID.randomUUID();service.upload(actor,project,id,UUID.randomUUID(),1,FileUpload.fromBytes("notes.txt","text/plain","hello".getBytes(StandardCharsets.UTF_8)));var ref=new AttachmentReservationStore(ds).readyReference(project,id);java.nio.file.Files.writeString(root.resolve(ref.key()),"other");assertThrows(RuntimeException.class,()->service.download(actor,project,id));
 }
}
