package com.yunect.devflow.workitem.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class WorkItemWorkflowConfigurationTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("workflow_config").withUsername("test").withPassword("test_password");
 @Test void defaultsAreIsolatedAndChangesAreAuthorizedVersionedAndIdempotent(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var manager=new SubjectRef("iss","manager",true);var viewer=new SubjectRef("iss","viewer",true);var a=new TrustedRequestContext(manager,tenant,"a");var b=new TrustedRequestContext(viewer,tenant,"b");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));access.grant(manager,other,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));access.grant(viewer,project,Set.of(ProjectAction.VIEW));var service=new WorkItemWorkflowConfiguration(ds,access);
  var original=service.get(b,project,WorkItemType.TASK);assertEquals(0,original.revision());assertTrue(original.edges().contains(new WorkItemWorkflowPort.Edge(WorkItemStatus.DONE,WorkItemStatus.IN_PROGRESS)));var edges=new HashSet<>(original.edges());edges.remove(new WorkItemWorkflowPort.Edge(WorkItemStatus.DONE,WorkItemStatus.IN_PROGRESS));var id=UUID.randomUUID();assertEquals(1,service.update(a,project,WorkItemType.TASK,0,id,edges));assertEquals(1,service.update(a,project,WorkItemType.TASK,0,id,edges));assertEquals(edges,service.get(b,project,WorkItemType.TASK).edges());assertEquals(0,service.get(a,other,WorkItemType.TASK).revision());assertEquals(0,service.get(a,project,WorkItemType.DEFECT).revision());assertThrows(ProjectAccessDeniedException.class,()->service.update(b,project,WorkItemType.TASK,1,UUID.randomUUID(),original.edges()));assertThrows(WorkItemConflictException.class,()->service.update(a,project,WorkItemType.TASK,0,id,original.edges()));assertEquals(1,service.history(a,project,WorkItemType.TASK,10).size());
  var broken=new HashSet<>(edges);broken.removeIf(e->e.to()==WorkItemStatus.DONE);assertThrows(IllegalArgumentException.class,()->service.update(a,project,WorkItemType.TASK,1,UUID.randomUUID(),broken));assertEquals(edges,service.get(b,project,WorkItemType.TASK).edges());
 }
 @Test void configuredEdgesControlRealTransitionsAndRetries(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
  var tenant=new TenantId("enforcement");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("iss","manager",true);var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());
  access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM,ProjectAction.VERIFY_DEFECT));
  var eligibility=new ProjectSubjectEligibilityPort(){public boolean canView(SubjectRef s,ProjectRef p){return true;}public boolean canPerform(SubjectRef s,ProjectRef p,ProjectAction action){return true;}};
  var config=new WorkItemWorkflowConfiguration(ds,access);var items=new JdbcWorkItemService(ds,access,eligibility);
  var task=items.create(actor,new CreateWorkItemCommand(project,"task"));var request=UUID.randomUUID();
  var started=items.transition(actor,project,task.id(),1,WorkItemStatus.IN_PROGRESS,null,request);
  var taskEdges=new HashSet<>(config.get(actor,project,WorkItemType.TASK).edges());taskEdges.remove(new WorkItemWorkflowPort.Edge(WorkItemStatus.TODO,WorkItemStatus.IN_PROGRESS));
  config.update(actor,project,WorkItemType.TASK,0,UUID.randomUUID(),taskEdges);
  assertEquals(started,items.transition(actor,project,task.id(),1,WorkItemStatus.IN_PROGRESS,null,request));
  var second=items.create(actor,new CreateWorkItemCommand(project,"second"));assertThrows(IllegalArgumentException.class,()->items.transition(actor,project,second.id(),1,WorkItemStatus.IN_PROGRESS));
  var defect=items.create(actor,new CreateWorkItemCommand(project,"defect",WorkItemType.DEFECT));items.transition(actor,project,defect.id(),1,WorkItemStatus.IN_PROGRESS);
  var ready=items.submitDefectForVerification(actor,project,defect.id(),2,user);var defectEdges=new HashSet<>(config.get(actor,project,WorkItemType.DEFECT).edges());defectEdges.remove(new WorkItemWorkflowPort.Edge(WorkItemStatus.READY_FOR_TEST,WorkItemStatus.IN_PROGRESS));
  config.update(actor,project,WorkItemType.DEFECT,0,UUID.randomUUID(),defectEdges);
  assertThrows(IllegalArgumentException.class,()->items.verifyDefect(actor,project,defect.id(),ready.version(),DefectVerificationResult.FAIL,"still broken"));
  assertEquals(WorkItemStatus.DONE,items.verifyDefect(actor,project,defect.id(),ready.version(),DefectVerificationResult.PASS,"verified").status());
 }
 @Test void concurrentUpdatesOfSameRevisionHaveExactlyOneWinner() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
  var tenant=new TenantId("workflow-race");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("iss","manager",true);var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));var config=new WorkItemWorkflowConfiguration(ds,access);
  var first=new HashSet<>(config.get(actor,project,WorkItemType.TASK).edges());var second=new HashSet<>(first);first.remove(new WorkItemWorkflowPort.Edge(WorkItemStatus.TODO,WorkItemStatus.BLOCKED));second.remove(new WorkItemWorkflowPort.Edge(WorkItemStatus.DONE,WorkItemStatus.IN_PROGRESS));
  var gate=new java.util.concurrent.CountDownLatch(1);var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
  try {var a=pool.submit(()->{gate.await();try{config.update(actor,project,WorkItemType.TASK,0,UUID.randomUUID(),first);return true;}catch(WorkItemConflictException e){return false;}});var b=pool.submit(()->{gate.await();try{config.update(actor,project,WorkItemType.TASK,0,UUID.randomUUID(),second);return true;}catch(WorkItemConflictException e){return false;}});gate.countDown();assertNotEquals(a.get(),b.get());assertEquals(1,config.get(actor,project,WorkItemType.TASK).revision());assertEquals(1,config.history(actor,project,WorkItemType.TASK,10).size());}finally{pool.shutdownNow();}
 }
 @Test void pagesHistoryByRevisionWithoutCrossProjectDisclosure(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);var tenant=new TenantId("history-pages");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var user=new SubjectRef("iss","manager",true);var viewer=new SubjectRef("iss","viewer",true);var actor=new TrustedRequestContext(user,tenant,"r");var reader=new TrustedRequestContext(viewer,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));access.grant(user,other,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));access.grant(viewer,project,Set.of(ProjectAction.VIEW));var config=new WorkItemWorkflowConfiguration(ds,access);var edges=config.get(actor,project,WorkItemType.TASK).edges();
  for(int i=0;i<3;i++)config.update(actor,project,WorkItemType.TASK,i,UUID.randomUUID(),edges);config.update(actor,other,WorkItemType.TASK,0,UUID.randomUUID(),edges);
  var first=config.historyPage(actor,project,WorkItemType.TASK,null,2);assertEquals(List.of(3L,2L),first.items().stream().map(WorkItemWorkflowPort.Event::revision).toList());assertEquals(2L,first.nextBefore());var second=config.historyPage(actor,project,WorkItemType.TASK,first.nextBefore(),2);assertEquals(List.of(1L),second.items().stream().map(WorkItemWorkflowPort.Event::revision).toList());assertNull(second.nextBefore());assertThrows(ProjectAccessDeniedException.class,()->config.historyPage(reader,project,WorkItemType.TASK,null,2));assertThrows(IllegalArgumentException.class,()->config.historyPage(actor,project,WorkItemType.TASK,0L,2));
 }
}
