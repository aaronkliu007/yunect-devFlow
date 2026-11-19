package com.yunect.devflow.requirement.internal;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.*;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.util.Set;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class RequirementTargetVersionServiceTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("target_version_test").withUsername("version_test").withPassword("test_password");
 @Test void linksOnlyVisibleCurrentVersionsWithIdempotencyAndAudit(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);RequirementSchemaMigrator.migrate(ds);var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var manager=new SubjectRef("iss","manager",true);var reader=new SubjectRef("iss","reader",true);var actor=new TrustedRequestContext(manager,tenant,"r");var viewer=new TrustedRequestContext(reader,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT,ProjectAction.MANAGE_PROJECT));access.grant(reader,project,Set.of(ProjectAction.VIEW));var requirements=new RequirementService(access,new JdbcRequirementStore(ds));var versions=new JdbcProjectReleaseVersion(ds,access);var service=new RequirementTargetVersionService(ds,access,requirements,versions);var requirement=UUID.randomUUID();requirements.create(actor,requirement,project,"需求","");var version=UUID.randomUUID();versions.create(actor,project,version,"V1",null);var request=UUID.randomUUID();
  assertEquals(0,service.get(actor,project,requirement).revision());var linked=service.change(actor,project,requirement,1,0,request,version,1L);assertEquals(version,linked.targetId());assertEquals("V1",linked.targetName());assertEquals(linked,service.change(actor,project,requirement,1,0,request,version,1L));assertThrows(RuntimeException.class,()->service.change(actor,project,requirement,1,0,UUID.randomUUID(),null,null));assertThrows(ProjectAccessDeniedException.class,()->service.change(viewer,project,requirement,1,1,UUID.randomUUID(),null,null));assertThrows(ProjectAccessDeniedException.class,()->service.get(actor,new ProjectRef(tenant,"other"),requirement));
  versions.transition(actor,project,version,1,UUID.randomUUID(),"ARCHIVED");assertEquals(version,service.get(viewer,project,requirement).targetId());assertThrows(RuntimeException.class,()->service.change(actor,project,requirement,1,1,UUID.randomUUID(),version,2L));var cleared=service.change(actor,project,requirement,1,1,UUID.randomUUID(),null,null);assertNull(cleared.targetId());assertEquals(2,service.history(actor,project,requirement,null,10).items().size());assertEquals("V1",service.history(actor,project,requirement,null,10).items().getFirst().oldTargetName());access.revoke(reader,project);assertThrows(ProjectAccessDeniedException.class,()->service.get(viewer,project,requirement));
  assertEquals(linked,service.change(actor,project,requirement,1,0,request,version,1L));
 }
 @Test void concurrentIdenticalRequestsReturnTheSameResult() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);RequirementSchemaMigrator.migrate(ds);var tenant=new TenantId("concurrent");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("iss","manager",true);var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT,ProjectAction.MANAGE_PROJECT));var requirements=new RequirementService(access,new JdbcRequirementStore(ds));var versions=new JdbcProjectReleaseVersion(ds,access);var service=new RequirementTargetVersionService(ds,access,requirements,versions);var requirement=UUID.randomUUID();requirements.create(actor,requirement,project,"需求","");var version=UUID.randomUUID();versions.create(actor,project,version,"V1",null);var request=UUID.randomUUID();var start=new java.util.concurrent.CountDownLatch(1);var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
  try{java.util.concurrent.Callable<com.yunect.devflow.requirement.api.RequirementTargetVersion> action=()->{start.await();return service.change(actor,project,requirement,1,0,request,version,1L);};var first=pool.submit(action);var second=pool.submit(action);start.countDown();assertEquals(first.get(10,java.util.concurrent.TimeUnit.SECONDS),second.get(10,java.util.concurrent.TimeUnit.SECONDS));assertEquals(1,service.history(actor,project,requirement,null,10).items().size());}finally{pool.shutdownNow();}
 }
}
