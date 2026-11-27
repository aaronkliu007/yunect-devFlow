package com.yunect.devflow.project.internal;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class JdbcProjectReleaseVersionTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("version_test").withUsername("version_test").withPassword("test_password");
 @Test void versionLifecycleIsScopedAuditedAndProtectedFromConflictingUpdates(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var manager=new SubjectRef("iss","manager",true);var reader=new SubjectRef("iss","reader",true);var actor=new TrustedRequestContext(manager,tenant,"r");var viewer=new TrustedRequestContext(reader,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));access.grant(reader,project,Set.of(ProjectAction.VIEW));var service=new JdbcProjectReleaseVersion(ds,access);var id=UUID.randomUUID();var due=LocalDate.of(2026,12,31);
  var first=service.create(actor,project,id,"V1.0",due);assertEquals("PLANNED",first.status());assertEquals(first,service.create(actor,project,id,"V1.0",due));assertThrows(RuntimeException.class,()->service.create(actor,project,UUID.randomUUID(),"v1.0",due));assertThrows(ProjectAccessDeniedException.class,()->service.create(viewer,project,UUID.randomUUID(),"V2.0",due));
  assertThrows(IllegalArgumentException.class,()->service.create(actor,project,UUID.randomUUID(),"未来版本",LocalDate.of(10000,1,1)));
  assertEquals(id,service.list(viewer,project,null,10).items().getFirst().id());assertThrows(ProjectAccessDeniedException.class,()->service.list(actor,new ProjectRef(tenant,"other"),null,10));var editRequest=UUID.randomUUID();var updated=service.revise(actor,project,id,1,editRequest,"V1.1",due);assertEquals(2,updated.revision());assertEquals(updated,service.revise(actor,project,id,1,editRequest,"V1.1",due));assertThrows(ProjectReleaseVersionConflictException.class,()->service.revise(actor,project,id,1,editRequest,"其他名称",due));assertThrows(ProjectReleaseVersionConflictException.class,()->service.revise(actor,project,id,1,editRequest,"V1.1",due.plusDays(1)));assertThrows(ProjectReleaseVersionConflictException.class,()->service.revise(actor,project,id,1,UUID.randomUUID(),"stale",due));
  access.grant(reader,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));assertThrows(ProjectReleaseVersionConflictException.class,()->service.revise(viewer,project,id,1,editRequest,"V1.1",due));
  var request=UUID.randomUUID();var released=service.transition(actor,project,id,2,request,"RELEASED");assertEquals("RELEASED",released.status());assertEquals(released,service.transition(actor,project,id,2,request,"RELEASED"));assertThrows(RuntimeException.class,()->service.transition(actor,project,id,2,request,"ARCHIVED"));assertThrows(RuntimeException.class,()->service.transition(actor,project,id,3,UUID.randomUUID(),"PLANNED"));assertEquals(3,service.history(actor,project,id,null,10).items().size());
  assertEquals("ARCHIVED",service.transition(actor,project,id,3,UUID.randomUUID(),"ARCHIVED").status());assertEquals(released,service.transition(actor,project,id,2,request,"RELEASED"));assertEquals(updated,service.revise(actor,project,id,1,editRequest,"V1.1",due));assertThrows(IllegalArgumentException.class,()->service.transition(actor,project,id,4,UUID.randomUUID(),null));access.revoke(manager,project);assertThrows(ProjectAccessDeniedException.class,()->service.revise(actor,project,id,1,editRequest,"V1.1",due));
  access.revoke(reader,project);assertThrows(ProjectAccessDeniedException.class,()->service.list(viewer,project,null,10));
 }
}
