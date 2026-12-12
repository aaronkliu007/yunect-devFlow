package com.yunect.devflow.release.internal;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;
@Testcontainers class JdbcReleaseReviewsTest {
 @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("release_test").withUsername("testuser").withPassword("testpass");
 @Test void assignmentAndResponseCannotRaceVersionArchival() throws Exception {
  var ds=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword());ReleaseSchemaMigrator.migrate(ds);com.yunect.devflow.project.internal.ProjectSchemaMigrator.migrate(ds);
  var tenant=new TenantId("assign-race");var project=new ProjectRef(tenant,"p");var manager=new SubjectRef("iss","manager",true);var reviewer=new SubjectRef("iss","reviewer",true);var actor=new TrustedRequestContext(manager,tenant,"r");var reader=new TrustedRequestContext(reviewer,tenant,"r");
  var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));access.grant(reviewer,project,Set.of(ProjectAction.VIEW));
  var versions=new com.yunect.devflow.project.internal.JdbcProjectReleaseVersion(ds,access);var service=new JdbcReleaseAssignments(ds,access,versions,(s,p)->s.equals(reviewer));
  var first=UUID.randomUUID();versions.create(actor,project,first,"assignment target",null);var newAssignment=UUID.randomUUID();
  rejectsDuringArchive(ds,first,()->service.assign(actor,project,first,1,newAssignment,"iss","reviewer","","",null));
  assertEquals(0,service.forVersion(actor,project,first,null,10).items().size());
  var second=UUID.randomUUID();versions.create(actor,project,second,"response target",null);var assignment=UUID.randomUUID();service.assign(actor,project,second,1,assignment,"iss","reviewer","","",null);
  rejectsDuringArchive(ds,second,()->service.respond(reader,project,assignment,UUID.randomUUID(),"APPROVED","ok"));
  assertEquals("PENDING",service.get(actor,project,assignment).state());
 }
 private static void rejectsDuringArchive(DriverManagerDataSource ds,UUID version,java.util.concurrent.Callable<?> action) throws Exception {
  var pool=java.util.concurrent.Executors.newSingleThreadExecutor();try(var connection=ds.getConnection()){connection.setAutoCommit(false);
   try(var update=connection.prepareStatement("UPDATE project_delivery_versions SET status='ARCHIVED',revision=2 WHERE id=?")){update.setString(1,version.toString());assertEquals(1,update.executeUpdate());}
   var started=new java.util.concurrent.CountDownLatch(1);var future=pool.submit(()->{started.countDown();return action.call();});assertTrue(started.await(5,java.util.concurrent.TimeUnit.SECONDS));
   try{assertThrows(java.util.concurrent.TimeoutException.class,()->future.get(1,java.util.concurrent.TimeUnit.SECONDS));}finally{connection.commit();}
   var failure=assertThrows(java.util.concurrent.ExecutionException.class,()->future.get(10,java.util.concurrent.TimeUnit.SECONDS));assertInstanceOf(IllegalStateException.class,failure.getCause());
  }finally{pool.shutdownNow();}
 }
 @Test void reviewCannotBeRecordedAgainstConcurrentlyArchivedVersion() throws Exception {
  var ds=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword()); ReleaseSchemaMigrator.migrate(ds);com.yunect.devflow.project.internal.ProjectSchemaMigrator.migrate(ds);
  var tenant=new TenantId("race");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("iss","manager",true);var actor=new TrustedRequestContext(user,tenant,"r");
  var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));
  var versions=new com.yunect.devflow.project.internal.JdbcProjectReleaseVersion(ds,access);var version=UUID.randomUUID();versions.create(actor,project,version,"release",java.time.LocalDate.of(2026,12,31));
  var reviews=new JdbcReleaseReviews(ds,access,versions);var pool=java.util.concurrent.Executors.newSingleThreadExecutor();
  try(var connection=ds.getConnection()) {connection.setAutoCommit(false);try(var update=connection.prepareStatement("UPDATE project_delivery_versions SET status='ARCHIVED',revision=2 WHERE id=?")){update.setString(1,version.toString());assertEquals(1,update.executeUpdate());}
   var started=new java.util.concurrent.CountDownLatch(1);var future=pool.submit(()->{started.countDown();return reviews.record(actor,project,version,1,UUID.randomUUID(),"APPROVED","ok","");});assertTrue(started.await(5,java.util.concurrent.TimeUnit.SECONDS));
   try{assertThrows(java.util.concurrent.TimeoutException.class,()->future.get(1,java.util.concurrent.TimeUnit.SECONDS));}finally{connection.commit();}
   var failure=assertThrows(java.util.concurrent.ExecutionException.class,()->future.get(10,java.util.concurrent.TimeUnit.SECONDS));assertInstanceOf(IllegalStateException.class,failure.getCause());assertTrue(reviews.list(actor,project,version,null,10).items().isEmpty());
  }finally{pool.shutdownNow();}
 }
 @Test void recordsIdempotentlyAndRestrictsProjectAccess(){
  var ds=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword());ReleaseSchemaMigrator.migrate(ds);var tenant=new TenantId("release");var project=new ProjectRef(tenant,"p");var manager=new SubjectRef("iss","manager",true);var viewer=new SubjectRef("iss","viewer",true);var ctx=new TrustedRequestContext(manager,tenant,"r");var read=new TrustedRequestContext(viewer,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));access.grant(viewer,project,Set.of(ProjectAction.VIEW));var id=UUID.randomUUID();var rev=new java.util.concurrent.atomic.AtomicLong(3);ProjectReleaseVersionReadPort versions=new ProjectReleaseVersionReadPort(){public ProjectReleaseVersion get(TrustedRequestContext a,ProjectRef p,UUID v){return new ProjectReleaseVersion(id,"V1",null,"PLANNED",rev.get());} public <T> T withLockedVersion(TrustedRequestContext a,ProjectRef p,UUID v,java.util.function.Supplier<T> action){return action.get();}};var service=new JdbcReleaseReviews(ds,access,versions);var request=UUID.randomUUID();var recorded=service.record(ctx,project,id,3,request,"APPROVED","评审通过","测试结果链接");assertEquals(recorded,service.record(ctx,project,id,3,request,"APPROVED","评审通过","测试结果链接"));assertEquals(1,service.list(read,project,id,null,20).items().size());assertThrows(RuntimeException.class,()->service.record(read,project,id,3,UUID.randomUUID(),"REJECTED","说明", ""));rev.set(4);assertThrows(IllegalStateException.class,()->service.record(ctx,project,id,3,UUID.randomUUID(),"APPROVED","说明", ""));assertEquals(recorded,service.record(ctx,project,id,3,request,"APPROVED","评审通过","测试结果链接"));access.revoke(viewer,project);assertThrows(RuntimeException.class,()->service.list(read,project,id,null,20));
 }
 @Test void assignedReviewerCanRespondButCannotReviewAChangedVersion(){
  var ds=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword());ReleaseSchemaMigrator.migrate(ds);var tenant=new TenantId("assignment");var project=new ProjectRef(tenant,"p");var manager=new SubjectRef("iss","manager",true);var reviewer=new SubjectRef("iss","reviewer",true);var outsider=new SubjectRef("iss","other",true);var m=new TrustedRequestContext(manager,tenant,"r");var r=new TrustedRequestContext(reviewer,tenant,"r");var o=new TrustedRequestContext(outsider,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));access.grant(reviewer,project,Set.of(ProjectAction.VIEW));access.grant(outsider,project,Set.of(ProjectAction.VIEW));var version=UUID.randomUUID();var rev=new java.util.concurrent.atomic.AtomicLong(1);ProjectReleaseVersionReadPort versions=new ProjectReleaseVersionReadPort(){public ProjectReleaseVersion get(TrustedRequestContext a,ProjectRef p,UUID v){return new ProjectReleaseVersion(version,"V1",null,"PLANNED",rev.get());} public <T> T withLockedVersion(TrustedRequestContext a,ProjectRef p,UUID v,java.util.function.Supplier<T> action){return action.get();}};var service=new JdbcReleaseAssignments(ds,access,versions,(s,p)->s.equals(reviewer));var id=UUID.randomUUID();var due=java.time.LocalDate.of(2026,12,1);var assigned=service.assign(m,project,version,1,id,"iss","reviewer","核对验收","测试记录 123",due);assertEquals(manager.issuer(),assigned.requesterIssuer());assertNull(assigned.resolverIssuer());assertEquals("核对验收",assigned.instructions());assertEquals("测试记录 123",assigned.basis());assertEquals(due,assigned.dueDate());assertEquals(assigned,service.assign(m,project,version,1,id,"iss","reviewer","核对验收","测试记录 123",due));assertThrows(IllegalStateException.class,()->service.assign(m,project,version,1,id,"iss","reviewer","变更说明","测试记录 123",due));assertEquals(1,service.mine(r,project,null,20).items().size());assertEquals(1,service.summary(m,project,version).pending());assertThrows(SecurityException.class,()->service.respond(o,project,id,UUID.randomUUID(),"APPROVED","ok"));rev.set(2);assertEquals(1,service.summary(m,project,version).oldPending());assertEquals(0,service.summary(m,project,version).pending());assertThrows(IllegalStateException.class,()->service.respond(r,project,id,UUID.randomUUID(),"APPROVED","ok"));rev.set(1);var request=UUID.randomUUID();var done=service.respond(r,project,id,request,"APPROVED","ok");assertEquals("COMPLETED",done.state());assertEquals(reviewer.issuer(),done.resolverIssuer());assertEquals(1,service.summary(m,project,version).approved());assertEquals(0,service.summary(m,project,version).pending());assertEquals(done,service.respond(r,project,id,request,"APPROVED","ok"));assertTrue(service.mine(r,project,null,20).items().isEmpty());
  var initial=service.myDispositions(m,project,List.of(id)).get(id);assertEquals(0,initial.revision());assertFalse(initial.handled());
  assertThrows(ProjectAccessDeniedException.class,()->service.myDispositions(o,project,List.of(id)));
  assertThrows(ProjectAccessDeniedException.class,()->service.setMyDisposition(o,project,id,0,true,UUID.randomUUID()));
  var followup=UUID.randomUUID();var handled=service.setMyDisposition(m,project,id,0,true,followup);assertTrue(handled.handled());assertEquals(1,handled.revision());assertEquals(handled,service.setMyDisposition(m,project,id,0,true,followup));
  assertFalse(service.setMyDisposition(m,project,id,1,false,UUID.randomUUID()).handled());assertThrows(IllegalStateException.class,()->service.setMyDisposition(m,project,id,0,true,followup));
  access.revoke(manager,project);assertThrows(ProjectAccessDeniedException.class,()->service.myDispositions(m,project,List.of(id)));assertThrows(ProjectAccessDeniedException.class,()->service.setMyDisposition(m,project,id,2,true,UUID.randomUUID()));
 }

}
