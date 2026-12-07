package com.yunect.devflow.requirement.internal;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.*;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class RequirementIterationServiceTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("iteration_test").withUsername("iteration_test").withPassword("test_password");
 @Test void concurrentIterationCancellationCannotProduceAStaleLink() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()); ProjectSchemaMigrator.migrate(ds); RequirementSchemaMigrator.migrate(ds);
  var tenant=new TenantId("race"); var project=new ProjectRef(tenant,"p"); var user=new SubjectRef("iss","manager",true); var actor=new TrustedRequestContext(user,tenant,"r");
  var access=new InMemoryProjectAccessService(new TenantBoundaryGuard()); access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT,ProjectAction.MANAGE_PROJECT));
  var requirements=new RequirementService(access,new JdbcRequirementStore(ds)); var iterations=new JdbcProjectIteration(ds,access); var links=new RequirementIterationService(ds,access,requirements,iterations);
  var requirement=UUID.randomUUID(); var iteration=UUID.randomUUID(); requirements.create(actor,requirement,project,"race",""); iterations.create(actor,project,iteration,"sprint",LocalDate.of(2026,12,1),LocalDate.of(2026,12,14));
  var pool=java.util.concurrent.Executors.newSingleThreadExecutor();
  try(var connection=ds.getConnection()) {
   connection.setAutoCommit(false);
   try(var update=connection.prepareStatement("UPDATE project_iterations SET status='CANCELLED',revision=2 WHERE id=?")) { update.setString(1,iteration.toString()); assertEquals(1,update.executeUpdate()); }
   var started=new java.util.concurrent.CountDownLatch(1);
   var future=pool.submit(()->{started.countDown();return links.change(actor,project,requirement,1,0,UUID.randomUUID(),iteration,1L);});
   assertTrue(started.await(5,java.util.concurrent.TimeUnit.SECONDS));
   try { assertThrows(java.util.concurrent.TimeoutException.class,()->future.get(1,java.util.concurrent.TimeUnit.SECONDS)); }
   finally { connection.commit(); }
   var failure=assertThrows(java.util.concurrent.ExecutionException.class,()->future.get(10,java.util.concurrent.TimeUnit.SECONDS));
   assertInstanceOf(RequirementConflictException.class,failure.getCause()); assertNull(links.get(actor,project,requirement).targetId());
  } finally { pool.shutdownNow(); }
 }
 @Test void linksAndUnlinksWithAuthorizationConcurrencyAndAudit(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);RequirementSchemaMigrator.migrate(ds);
  var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var manager=new SubjectRef("iss","manager",true);var reader=new SubjectRef("iss","reader",true);var actor=new TrustedRequestContext(manager,tenant,"r");var viewer=new TrustedRequestContext(reader,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT,ProjectAction.MANAGE_PROJECT));access.grant(manager,other,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT,ProjectAction.MANAGE_PROJECT));access.grant(reader,project,Set.of(ProjectAction.VIEW));
  var requirements=new RequirementService(access,new JdbcRequirementStore(ds));var iterations=new JdbcProjectIteration(ds,access);var service=new RequirementIterationService(ds,access,requirements,iterations);var requirement=UUID.randomUUID();requirements.create(actor,requirement,project,"需求","");var iteration=UUID.randomUUID();iterations.create(actor,project,iteration,"迭代一",LocalDate.of(2026,12,1),LocalDate.of(2026,12,14));var request=UUID.randomUUID();
  assertEquals(0,service.get(actor,project,requirement).revision());var linked=service.change(actor,project,requirement,1,0,request,iteration,1L);assertEquals(iteration,linked.targetId());assertEquals(linked,service.change(actor,project,requirement,1,0,request,iteration,1L));assertEquals(requirement,service.references(viewer,project,iteration,null,10).items().getFirst().id());
  assertThrows(RuntimeException.class,()->service.change(actor,project,requirement,1,0,UUID.randomUUID(),null,null));assertThrows(ProjectAccessDeniedException.class,()->service.change(viewer,project,requirement,1,1,UUID.randomUUID(),null,null));assertThrows(RuntimeException.class,()->service.references(actor,other,iteration,null,10));
  iterations.transition(actor,project,iteration,1,UUID.randomUUID(),"CANCELLED");assertThrows(RuntimeException.class,()->service.change(actor,project,requirement,1,1,UUID.randomUUID(),iteration,2L));assertNull(service.change(actor,project,requirement,1,1,UUID.randomUUID(),null,null).targetId());assertEquals(2,service.history(actor,project,requirement,null,10).items().size());assertEquals(0,service.references(viewer,project,iteration,null,10).items().size());access.revoke(reader,project);assertThrows(ProjectAccessDeniedException.class,()->service.get(viewer,project,requirement));
 }
 @Test void filtersIterationWithStatusAndKeywordBeforePagination(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);RequirementSchemaMigrator.migrate(ds);var tenant=new TenantId("filter");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var user=new SubjectRef("iss","manager",true);var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT,ProjectAction.MANAGE_PROJECT));var requirements=new RequirementService(access,new JdbcRequirementStore(ds));var iterations=new JdbcProjectIteration(ds,access);var links=new RequirementIterationService(ds,access,requirements,iterations);var lifecycle=new RequirementLifecycleService(ds,access,requirements);var iteration=UUID.randomUUID();iterations.create(actor,project,iteration,"迭代",LocalDate.of(2026,12,1),LocalDate.of(2026,12,14));var first=UUID.randomUUID();var second=UUID.randomUUID();var otherId=UUID.randomUUID();requirements.create(actor,first,project,"筛选需求一","");requirements.create(actor,second,project,"筛选需求二","");requirements.create(actor,otherId,project,"筛选需求三","");links.change(actor,project,first,1,0,UUID.randomUUID(),iteration,1L);links.change(actor,project,second,1,0,UUID.randomUUID(),iteration,1L);
  lifecycle.change(actor,project,first,1,0,UUID.randomUUID(),"IN_PROGRESS","");
  var counts=links.statusCounts(actor,project,iteration);assertEquals(1L,counts.get("PLANNED"));assertEquals(1L,counts.get("IN_PROGRESS"));assertEquals(2L,counts.values().stream().mapToLong(Long::longValue).sum());assertThrows(ProjectAccessDeniedException.class,()->links.statusCounts(actor,other,iteration));
  var page=lifecycle.search(actor,project,"ALL",null,1,"筛选",iteration);assertEquals(1,page.items().size());assertNotNull(page.nextCursor());var next=lifecycle.search(actor,project,"ALL",UUID.fromString(page.nextCursor()),1,"筛选",iteration);assertEquals(1,next.items().size());assertNull(next.nextCursor());assertNotEquals(otherId,next.items().getFirst().id());assertEquals(1,lifecycle.search(actor,project,"IN_PROGRESS",null,10,"筛选",iteration).items().size());lifecycle.change(actor,project,first,1,1,UUID.randomUUID(),"READY_FOR_ACCEPTANCE","");lifecycle.change(actor,project,first,1,2,UUID.randomUUID(),"ACCEPTED","通过");assertEquals(1L,links.statusCounts(actor,project,iteration).get("ACCEPTED"));requirements.revise(actor,first,project,1,"筛选需求一更新","");assertEquals(1L,links.statusCounts(actor,project,iteration).get("STALE"));assertFalse(links.statusCounts(actor,project,iteration).containsKey("ACCEPTED"));assertThrows(ProjectAccessDeniedException.class,()->lifecycle.search(actor,other,"ALL",null,10,"",iteration));access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->lifecycle.search(actor,project,"ALL",null,10,"",iteration));
 }
}
