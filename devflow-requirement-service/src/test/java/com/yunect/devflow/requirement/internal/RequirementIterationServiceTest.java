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
 @Test void linksAndUnlinksWithAuthorizationConcurrencyAndAudit(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);RequirementSchemaMigrator.migrate(ds);
  var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var manager=new SubjectRef("iss","manager",true);var reader=new SubjectRef("iss","reader",true);var actor=new TrustedRequestContext(manager,tenant,"r");var viewer=new TrustedRequestContext(reader,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT,ProjectAction.MANAGE_PROJECT));access.grant(manager,other,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT,ProjectAction.MANAGE_PROJECT));access.grant(reader,project,Set.of(ProjectAction.VIEW));
  var requirements=new RequirementService(access,new JdbcRequirementStore(ds));var iterations=new JdbcProjectIteration(ds,access);var service=new RequirementIterationService(ds,access,requirements,iterations);var requirement=UUID.randomUUID();requirements.create(actor,requirement,project,"需求","");var iteration=UUID.randomUUID();iterations.create(actor,project,iteration,"迭代一",LocalDate.of(2026,12,1),LocalDate.of(2026,12,14));var request=UUID.randomUUID();
  assertEquals(0,service.get(actor,project,requirement).revision());var linked=service.change(actor,project,requirement,1,0,request,iteration,1L);assertEquals(iteration,linked.targetId());assertEquals(linked,service.change(actor,project,requirement,1,0,request,iteration,1L));assertEquals(requirement,service.references(viewer,project,iteration,null,10).items().getFirst().id());
  assertThrows(RuntimeException.class,()->service.change(actor,project,requirement,1,0,UUID.randomUUID(),null,null));assertThrows(ProjectAccessDeniedException.class,()->service.change(viewer,project,requirement,1,1,UUID.randomUUID(),null,null));assertThrows(RuntimeException.class,()->service.references(actor,other,iteration,null,10));
  iterations.transition(actor,project,iteration,1,UUID.randomUUID(),"CANCELLED");assertThrows(RuntimeException.class,()->service.change(actor,project,requirement,1,1,UUID.randomUUID(),iteration,2L));assertNull(service.change(actor,project,requirement,1,1,UUID.randomUUID(),null,null).targetId());assertEquals(2,service.history(actor,project,requirement,null,10).items().size());assertEquals(0,service.references(viewer,project,iteration,null,10).items().size());access.revoke(reader,project);assertThrows(ProjectAccessDeniedException.class,()->service.get(viewer,project,requirement));
 }
}
