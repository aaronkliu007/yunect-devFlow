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
@Testcontainers class RequirementLifecycleServiceTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("lifecycle_test").withUsername("lifecycle_test").withPassword("test_password");
 @Test void requiresManualVersionBoundAcceptanceAndPreservesHistory(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);RequirementSchemaMigrator.migrate(ds);var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var manager=new SubjectRef("iss","manager",true);var reader=new SubjectRef("iss","reader",true);var actor=new TrustedRequestContext(manager,tenant,"r");var viewer=new TrustedRequestContext(reader,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));access.grant(reader,project,Set.of(ProjectAction.VIEW));var requirements=new RequirementService(access,new JdbcRequirementStore(ds));var service=new RequirementLifecycleService(ds,access,requirements);var id=UUID.randomUUID();requirements.create(actor,id,project,"需求","");assertEquals("PLANNED",service.get(viewer,project,id).status());assertThrows(RuntimeException.class,()->service.change(actor,project,id,1,0,UUID.randomUUID(),"ACCEPTED","通过"));assertThrows(ProjectAccessDeniedException.class,()->service.change(viewer,project,id,1,0,UUID.randomUUID(),"IN_PROGRESS",""));
  var request=UUID.randomUUID();var started=service.change(actor,project,id,1,0,request,"IN_PROGRESS","");assertEquals(started,service.change(actor,project,id,1,0,request,"IN_PROGRESS",""));service.change(actor,project,id,1,1,UUID.randomUUID(),"READY_FOR_ACCEPTANCE","");assertThrows(IllegalArgumentException.class,()->service.change(actor,project,id,1,2,UUID.randomUUID(),"ACCEPTED",""));service.change(actor,project,id,1,2,UUID.randomUUID(),"ACCEPTED","已与业务确认");assertFalse(service.get(viewer,project,id).acceptanceOutdated());requirements.revise(actor,id,project,1,"需求变更","");assertTrue(service.get(viewer,project,id).acceptanceOutdated());assertEquals(3,service.history(viewer,project,id,null,10).items().size());assertThrows(RequirementConflictException.class,()->service.change(actor,project,id,1,3,UUID.randomUUID(),"IN_PROGRESS",""));service.change(actor,project,id,2,3,UUID.randomUUID(),"IN_PROGRESS","重新处理");access.revoke(reader,project);assertThrows(ProjectAccessDeniedException.class,()->service.get(viewer,project,id));
 }
 @Test void concurrentRetryCreatesOneStateEvent() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);RequirementSchemaMigrator.migrate(ds);var tenant=new TenantId("concurrent");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("iss","manager",true);var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));var requirements=new RequirementService(access,new JdbcRequirementStore(ds));var service=new RequirementLifecycleService(ds,access,requirements);var id=UUID.randomUUID();requirements.create(actor,id,project,"需求","");var request=UUID.randomUUID();var start=new java.util.concurrent.CountDownLatch(1);var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
  try{java.util.concurrent.Callable<com.yunect.devflow.requirement.api.RequirementLifecycle> action=()->{start.await();return service.change(actor,project,id,1,0,request,"IN_PROGRESS","");};var first=pool.submit(action);var second=pool.submit(action);start.countDown();assertEquals(first.get(10,java.util.concurrent.TimeUnit.SECONDS),second.get(10,java.util.concurrent.TimeUnit.SECONDS));assertEquals(1,service.history(actor,project,id,null,10).items().size());}finally{pool.shutdownNow();}
 }

}
