package com.yunect.devflow.project.internal;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
@Testcontainers class JdbcProjectIterationTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("iteration_test").withUsername("iteration_test").withPassword("test_password");
 @Test void lifecycleIsScopedAuditedAndIdempotent(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);
  var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var user=new SubjectRef("iss","manager",true);var reader=new SubjectRef("iss","reader",true);var actor=new TrustedRequestContext(user,tenant,"r");var viewer=new TrustedRequestContext(reader,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());
  access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));access.grant(reader,project,Set.of(ProjectAction.VIEW));access.grant(user,other,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));
  var service=new JdbcProjectIteration(ds,access);var id=UUID.randomUUID();var start=LocalDate.of(2026,12,1);var end=start.plusDays(13);
  var created=service.create(actor,project,id,"迭代一",start,end);assertEquals("PLANNED",created.status());assertEquals(created,service.create(actor,project,id,"迭代一",start,end));
  assertThrows(ProjectAccessDeniedException.class,()->service.create(viewer,project,UUID.randomUUID(),"迭代二",start,end));
  assertThrows(IllegalArgumentException.class,()->service.create(actor,project,UUID.randomUUID(),"日期错误",end,start));
  assertTrue(service.list(actor,other,null,20).items().isEmpty());assertEquals(id,service.list(viewer,project,null,20).items().getFirst().id());
  var editRequest=UUID.randomUUID();var edited=service.revise(actor,project,id,1,editRequest,"迭代甲",start,end);assertEquals(edited,service.revise(actor,project,id,1,editRequest,"迭代甲",start,end));assertThrows(ProjectIterationConflictException.class,()->service.revise(actor,project,id,1,editRequest,"不同内容",start,end));
  var request=UUID.randomUUID();var started=service.transition(actor,project,id,2,request,"ACTIVE");assertEquals(started,service.transition(actor,project,id,2,request,"ACTIVE"));
  assertThrows(ProjectIterationConflictException.class,()->service.transition(actor,project,id,2,UUID.randomUUID(),"COMPLETED"));
  assertEquals("COMPLETED",service.transition(actor,project,id,3,UUID.randomUUID(),"COMPLETED").status());assertEquals(4,service.history(viewer,project,id,null,20).items().size());
  access.revoke(reader,project);assertThrows(ProjectAccessDeniedException.class,()->service.list(viewer,project,null,20));
 }
 @Test void batchReturnsOnlyIterationsInAuthorizedProject(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);var tenant=new TenantId("batch");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var user=new SubjectRef("iss","manager",true);var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));access.grant(user,other,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));var service=new JdbcProjectIteration(ds,access);var id=UUID.randomUUID();var foreign=UUID.randomUUID();var date=LocalDate.of(2026,12,1);service.create(actor,project,id,"旧名称",date,date);service.create(actor,other,foreign,"其他",date,date);service.revise(actor,project,id,1,UUID.randomUUID(),"新名称",date,date);var result=service.batch(actor,project,List.of(id,foreign,UUID.randomUUID()));assertEquals(1,result.size());assertEquals("新名称",result.get(id).name());assertThrows(IllegalArgumentException.class,()->service.batch(actor,project,java.util.Collections.nCopies(101,id)));access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->service.batch(actor,project,List.of(id)));
 }
}
