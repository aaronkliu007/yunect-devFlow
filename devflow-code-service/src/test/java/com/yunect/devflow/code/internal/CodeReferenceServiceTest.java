package com.yunect.devflow.code.internal;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;
@Testcontainers class CodeReferenceServiceTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("code_ref").withUsername("test").withPassword("test_password");
 @Test void linksRevokesAndReplaysOnlyWithinTheAuthorizedProject(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());CodeReferenceSchemaMigrator.migrate(ds);var user=new SubjectRef("iss","alice",true);var other=new SubjectRef("iss","bob",true);var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(user,tenant,"r");var read=new TrustedRequestContext(other,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.UPDATE_WORK_ITEM));access.grant(other,project,Set.of(ProjectAction.VIEW));var item=UUID.randomUUID();var service=new CodeReferenceService(ds,access,(a,p,id)->{if(!p.equals(project) || !id.equals(item))throw new IllegalArgumentException("missing work item");});var id=UUID.randomUUID();var sha="a".repeat(40);var repo="https://git.example/team/repo";var commit=repo+"/-/commit/"+sha;
  var link=service.create(actor,project,item,id,repo,sha,commit);assertEquals(link,service.create(actor,project,item,id,repo,sha,commit));assertEquals(1,service.page(read,project,item,null,10).items().size());assertThrows(ProjectAccessDeniedException.class,()->service.create(read,project,item,UUID.randomUUID(),repo,sha,commit));assertThrows(CodeReferenceConflictException.class,()->service.create(actor,project,item,UUID.randomUUID(),repo,sha,commit));assertThrows(CodeReferenceConflictException.class,()->service.create(actor,project,item,id,repo,"b".repeat(40),commit));
  var request=UUID.randomUUID();var revoked=service.revoke(actor,project,item,id,request,"关联错误");assertNotNull(revoked.revokedAt());assertEquals(revoked,service.revoke(actor,project,item,id,request,"关联错误"));assertThrows(CodeReferenceConflictException.class,()->service.revoke(actor,project,item,id,request,"其他原因"));assertNotNull(service.create(actor,project,item,id,repo,sha,commit).revokedAt());assertEquals(1,service.page(actor,project,item,null,10).items().size());assertNotNull(service.create(actor,project,item,UUID.randomUUID(),repo,sha,commit));assertThrows(IllegalArgumentException.class,()->service.create(actor,project,item,UUID.randomUUID(),repo,"invalid",commit));assertThrows(IllegalArgumentException.class,()->service.create(actor,project,item,UUID.randomUUID(),repo,sha,"https://evil.example/commit"));assertThrows(IllegalArgumentException.class,()->service.create(actor,project,item,UUID.randomUUID(),repo,sha,commit+"?token=secret"));access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->service.page(actor,project,item,null,10));
 }

 @Test void concurrentRetriesProduceOneReferenceAndOneRevocation() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());CodeReferenceSchemaMigrator.migrate(ds);
  var tenant=new TenantId("concurrent");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("iss","alice",true);var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.UPDATE_WORK_ITEM));
  var item=UUID.randomUUID();var service=new CodeReferenceService(ds,access,(a,p,id)->{if(!p.equals(project)||!id.equals(item))throw new IllegalArgumentException();});var id=UUID.randomUUID();var repo="https://git.example/team/repo";var sha="b".repeat(40);var url=repo+"/commit/"+sha;var start=new java.util.concurrent.CountDownLatch(1);
  try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)) {
   var first=pool.submit(()->{start.await();return service.create(actor,project,item,id,repo,sha,url);});var second=pool.submit(()->{start.await();return service.create(actor,project,item,id,repo,sha,url);});start.countDown();assertEquals(first.get(),second.get());
   var request=UUID.randomUUID();var begin=new java.util.concurrent.CountDownLatch(1);var revoke1=pool.submit(()->{begin.await();return service.revoke(actor,project,item,id,request,"重复关联");});var revoke2=pool.submit(()->{begin.await();return service.revoke(actor,project,item,id,request,"重复关联");});begin.countDown();assertEquals(revoke1.get(),revoke2.get());assertEquals(1,service.page(actor,project,item,null,10).items().size());
  }
 }
}
