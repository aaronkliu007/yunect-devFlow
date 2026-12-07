package com.yunect.devflow.requirement.internal;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.*;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
@Testcontainers class RequirementCriteriaServiceTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("criteria_test").withUsername("criteria_test").withPassword("test_password");
 @Test void criteriaAreVersionedAndSurviveOrdinaryRequirementEdits(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);RequirementSchemaMigrator.migrate(ds);var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var manager=new SubjectRef("iss","manager",true);var reader=new SubjectRef("iss","reader",true);var actor=new TrustedRequestContext(manager,tenant,"r");var viewer=new TrustedRequestContext(reader,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));access.grant(reader,project,Set.of(ProjectAction.VIEW));var requirements=new RequirementService(access,new JdbcRequirementStore(ds));var service=new RequirementCriteriaService(ds,access,requirements);var id=UUID.randomUUID();requirements.create(actor,id,project,"需求","说明");assertEquals("",service.get(viewer,project,id,1).criteria());assertThrows(ProjectAccessDeniedException.class,()->service.change(viewer,project,id,1,UUID.randomUUID(),"验收条件"));var request=UUID.randomUUID();var result=service.change(actor,project,id,1,request,"可以登录");assertEquals(2,result.version());assertEquals(result,service.change(actor,project,id,1,request,"可以登录"));assertEquals(1,service.history(viewer,project,id,null,10).items().size());assertEquals("manager",service.history(viewer,project,id,null,10).items().getFirst().subject());assertEquals("",service.get(viewer,project,id,1).criteria());assertEquals("可以登录",service.get(viewer,project,id,2).criteria());requirements.revise(actor,id,project,2,"新标题","新说明");assertEquals("可以登录",service.get(viewer,project,id,3).criteria());requirements.appendConclusion(actor,project,id,3,"确认","会议",UUID.randomUUID());assertEquals("可以登录",service.get(viewer,project,id,4).criteria());service.change(actor,project,id,4,UUID.randomUUID(),"第二版标准");var history=service.history(viewer,project,id,null,1);assertEquals(5,history.items().getFirst().version());assertEquals(5,history.nextCursor());assertEquals(2,service.history(viewer,project,id,history.nextCursor(),1).items().getFirst().version());assertThrows(RequirementConflictException.class,()->service.change(actor,project,id,2,UUID.randomUUID(),"旧条件"));assertThrows(ProjectAccessDeniedException.class,()->service.get(actor,new ProjectRef(tenant,"other"),id,1));
 }
 @Test void concurrentRetryIsIdempotentAndInvalidatesPriorAcceptance() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);RequirementSchemaMigrator.migrate(ds);var tenant=new TenantId("concurrent");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("iss","manager",true);var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));var requirements=new RequirementService(access,new JdbcRequirementStore(ds));var lifecycle=new RequirementLifecycleService(ds,access,requirements);var service=new RequirementCriteriaService(ds,access,requirements);var id=UUID.randomUUID();requirements.create(actor,id,project,"需求","");lifecycle.change(actor,project,id,1,0,UUID.randomUUID(),"IN_PROGRESS","");lifecycle.change(actor,project,id,1,1,UUID.randomUUID(),"READY_FOR_ACCEPTANCE","");lifecycle.change(actor,project,id,1,2,UUID.randomUUID(),"ACCEPTED","确认");var request=UUID.randomUUID();var start=new java.util.concurrent.CountDownLatch(1);var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
  try{java.util.concurrent.Callable<com.yunect.devflow.requirement.api.RequirementCriteria> action=()->{start.await();return service.change(actor,project,id,1,request,"新条件");};var first=pool.submit(action);var second=pool.submit(action);start.countDown();assertEquals(first.get(10,java.util.concurrent.TimeUnit.SECONDS),second.get(10,java.util.concurrent.TimeUnit.SECONDS));assertEquals(2,requirements.getCurrent(actor,project,id).version());assertTrue(lifecycle.get(actor,project,id).acceptanceOutdated());}finally{pool.shutdownNow();}
 }

 @Test void criteriaReadsRecheckAccessBeforeReturningData() {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());
  RequirementSchemaMigrator.migrate(ds);
  var tenant=new TenantId("revoked");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("iss","manager",true);var actor=new TrustedRequestContext(user,tenant,"r");
  var base=new InMemoryProjectAccessService(new TenantBoundaryGuard());base.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));
  var requirements=new RequirementService(base,new JdbcRequirementStore(ds));var id=UUID.randomUUID();requirements.create(actor,id,project,"requirement","");
  new RequirementCriteriaService(ds,base,requirements).change(actor,project,id,1,UUID.randomUUID(),"private criteria");
  var checks=new java.util.concurrent.atomic.AtomicInteger();
  ProjectAccessPort access=(context,p,action)->{if(checks.incrementAndGet()>1)throw new ProjectAccessDeniedException("access revoked");base.requireAccess(context,p,action);};
  var service=new RequirementCriteriaService(ds,access,requirements);
  assertThrows(ProjectAccessDeniedException.class,()->service.get(actor,project,id,2));
  checks.set(0);
  assertThrows(ProjectAccessDeniedException.class,()->service.history(actor,project,id,null,10));
 }

}
