package com.yunect.devflow.workitem.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class WorkItemAcknowledgementServiceTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("ack_test").withUsername("ack_test").withPassword("test_password");
 @Test void calculatesNextWorkdayFromShanghaiDateForWeekendAndWeekday(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
  var tenant=new TenantId("workday-boundaries");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("iss","user",true);var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));var items=new JdbcWorkItemService(ds,access,(s,p)->true);
  var shanghai = java.time.ZoneId.of("Asia/Shanghai");
  var instants = List.of("2026-12-11T16:30:00Z", "2026-12-13T15:59:59.999999999Z", "2026-12-13T16:00:00Z");
  var expectedDates = List.of("2026-12-14", "2026-12-14", "2026-12-15");
  for (int n = 0; n < instants.size(); n++) {
   var instant = java.time.Instant.parse(instants.get(n));
   var service = new WorkItemAcknowledgementService(ds, access, java.time.Clock.fixed(instant, shanghai));
   var item = items.create(actor, new CreateWorkItemCommand(project, "日期边界 " + n));
   items.assign(actor, project, item.id(), 1, user);
   var requestId = UUID.randomUUID();
   var receipt = service.acknowledge(actor, project, item.id(), 2, requestId);
   assertEquals(instant.truncatedTo(java.time.temporal.ChronoUnit.MICROS), receipt.acknowledgedAt());
   assertEquals(java.time.LocalDate.parse(expectedDates.get(n)), items.plan(actor, project, item.id()).plan().dueDate());
   assertEquals(receipt.acknowledgedAt(), items.planHistory(actor, project, item.id()).getFirst().occurredAt());
   var laterClock = java.time.Clock.offset(java.time.Clock.fixed(instant, shanghai), java.time.Duration.ofDays(3));
   var retry = new WorkItemAcknowledgementService(ds, access, laterClock);
   assertEquals(receipt, retry.acknowledge(actor, project, item.id(), 2, requestId));
   assertEquals(1, items.planHistory(actor, project, item.id()).size());
  }
 }
 @Test void setsMissingDueDateToNextWeekdayOnceAndPreservesExistingPlan(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
  var tenant=new TenantId("auto-due");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("iss","user",true);var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));
  var items=new JdbcWorkItemService(ds,access,(s,p)->true);var clock=java.time.Clock.fixed(java.time.Instant.parse("2026-12-11T02:00:00Z"),java.time.ZoneId.of("Asia/Shanghai"));var service=new WorkItemAcknowledgementService(ds,access,clock);
  var item=items.create(actor,new CreateWorkItemCommand(project,"周五接手"));items.assign(actor,project,item.id(),1,user);var request=UUID.randomUUID();service.acknowledge(actor,project,item.id(),2,request);service.acknowledge(actor,project,item.id(),2,request);
  assertEquals(java.time.LocalDate.of(2026,12,14),items.plan(actor,project,item.id()).plan().dueDate());assertEquals(3,items.get(actor,project,item.id()).version());assertEquals(1,items.planHistory(actor,project,item.id()).size());
  var planned=items.create(actor,new CreateWorkItemCommand(project,"已有计划"));items.assign(actor,project,planned.id(),1,user);items.updatePlan(actor,project,planned.id(),2,new WorkItemPlan("已有计划",WorkItemPriority.NORMAL,null,java.time.LocalDate.of(2026,12,25)));service.acknowledge(actor,project,planned.id(),2,UUID.randomUUID());assertEquals(java.time.LocalDate.of(2026,12,25),items.plan(actor,project,planned.id()).plan().dueDate());assertEquals(3,items.get(actor,project,planned.id()).version());
  var future=items.create(actor,new CreateWorkItemCommand(project,"未来开始"));items.assign(actor,project,future.id(),1,user);items.updatePlan(actor,project,future.id(),2,new WorkItemPlan("未来开始",WorkItemPriority.HIGH,java.time.LocalDate.of(2026,12,19),null));service.acknowledge(actor,project,future.id(),2,UUID.randomUUID());assertEquals(java.time.LocalDate.of(2026,12,21),items.plan(actor,project,future.id()).plan().dueDate());assertEquals(4,items.get(actor,project,future.id()).version());
  var defect=items.create(actor,new CreateWorkItemCommand(project,"缺陷",WorkItemType.DEFECT));items.assign(actor,project,defect.id(),1,user);service.acknowledge(actor,project,defect.id(),2,UUID.randomUUID());assertNull(items.plan(actor,project,defect.id()).plan().dueDate());assertEquals(2,items.get(actor,project,defect.id()).version());
  var done=items.create(actor,new CreateWorkItemCommand(project,"已完成任务"));items.assign(actor,project,done.id(),1,user);items.transition(actor,project,done.id(),2,WorkItemStatus.IN_PROGRESS);items.transition(actor,project,done.id(),3,WorkItemStatus.DONE);service.acknowledge(actor,project,done.id(),2,UUID.randomUUID());assertNull(items.plan(actor,project,done.id()).plan().dueDate());assertEquals(4,items.get(actor,project,done.id()).version());
 }
 @Test void concurrentManualPlanningCannotBeOverwrittenByAcknowledgement() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
  var tenant=new TenantId("ack-plan-race");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("iss","user",true);var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));
  var items=new JdbcWorkItemService(ds,access,(s,p)->true);var clock=java.time.Clock.fixed(java.time.Instant.parse("2026-12-11T02:00:00Z"),java.time.ZoneId.of("Asia/Shanghai"));var service=new WorkItemAcknowledgementService(ds,access,clock);
  var item=items.create(actor,new CreateWorkItemCommand(project,"并发排期"));items.assign(actor,project,item.id(),1,user);var manual=java.time.LocalDate.of(2026,12,25);var gate=new java.util.concurrent.CountDownLatch(1);var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
  try{
   var ack=pool.submit(()->{gate.await();return service.acknowledge(actor,project,item.id(),2,UUID.randomUUID());});
   var plan=pool.submit(()->{gate.await();try{items.updatePlan(actor,project,item.id(),2,new WorkItemPlan("并发排期",WorkItemPriority.NORMAL,null,manual));return true;}catch(WorkItemConflictException conflict){return false;}});
   gate.countDown();assertTrue(ack.get(10,java.util.concurrent.TimeUnit.SECONDS).acknowledged());boolean saved=plan.get(10,java.util.concurrent.TimeUnit.SECONDS);
   assertEquals(saved?manual:java.time.LocalDate.of(2026,12,14),items.plan(actor,project,item.id()).plan().dueDate());assertEquals(1,items.planHistory(actor,project,item.id()).size());
  }finally{pool.shutdownNow();}
 }
 @Test void failedAutomaticPlanHistoryRollsBackAcknowledgementAndAllowsRetry(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
  var tenant=new TenantId("ack-rollback");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("iss","developer",true);var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));
  var items=new JdbcWorkItemService(ds,access,(s,p)->true);var clock=java.time.Clock.fixed(java.time.Instant.parse("2026-12-11T02:00:00Z"),java.time.ZoneId.of("Asia/Shanghai"));var service=new WorkItemAcknowledgementService(ds,access,clock);var item=items.create(actor,new CreateWorkItemCommand(project,"失败回滚"));items.assign(actor,project,item.id(),1,user);var request=UUID.randomUUID();var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);
  jdbc.execute("ALTER TABLE work_item_plan_history ADD CONSTRAINT reject_ack_test CHECK (tenant_id <> 'ack-rollback')");
  try{assertThrows(RuntimeException.class,()->service.acknowledge(actor,project,item.id(),2,request));}finally{jdbc.execute("ALTER TABLE work_item_plan_history DROP CHECK reject_ack_test");}
  assertFalse(service.current(actor,project,item.id()).acknowledged());assertNull(items.plan(actor,project,item.id()).plan().dueDate());assertEquals(2,items.get(actor,project,item.id()).version());assertTrue(items.planHistory(actor,project,item.id()).isEmpty());
  assertTrue(service.acknowledge(actor,project,item.id(),2,request).acknowledged());assertEquals(java.time.LocalDate.of(2026,12,14),items.plan(actor,project,item.id()).plan().dueDate());assertEquals(3,items.get(actor,project,item.id()).version());assertEquals(1,items.planHistory(actor,project,item.id()).size());
 }
 @Test void confirmsOnlyCurrentAssignmentAndRetainsHistoryAcrossReassignment(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
  var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var manager=new SubjectRef("iss","manager",true);var user=new SubjectRef("iss","developer",true);var stranger=new SubjectRef("other","developer",true);var actor=new TrustedRequestContext(manager,tenant,"r");var developer=new TrustedRequestContext(user,tenant,"r");var other=new TrustedRequestContext(stranger,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());
  access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));access.grant(user,project,Set.of(ProjectAction.VIEW));access.grant(stranger,project,Set.of(ProjectAction.VIEW));
  var items=new JdbcWorkItemService(ds,access,(s,p)->true);var service=new WorkItemAcknowledgementService(ds,access);var item=items.create(actor,new CreateWorkItemCommand(project,"研发任务"));assertNull(service.current(actor,project,item.id()).assignmentVersion());
  items.assign(actor,project,item.id(),1,user);var state=service.current(developer,project,item.id());assertEquals(2L,state.assignmentVersion());assertEquals(false,state.acknowledged());assertTrue(state.canAcknowledge());assertFalse(service.current(other,project,item.id()).canAcknowledge());assertThrows(SecurityException.class,()->service.acknowledge(other,project,item.id(),2,UUID.randomUUID()));
  var request=UUID.randomUUID();var accepted=service.acknowledge(developer,project,item.id(),2,request);assertTrue(accepted.acknowledged());assertNotNull(accepted.acknowledgedAt());assertEquals(accepted,service.acknowledge(developer,project,item.id(),2,request));assertThrows(WorkItemConflictException.class,()->service.acknowledge(developer,project,item.id(),2,UUID.randomUUID()));assertEquals(WorkItemStatus.TODO,items.get(actor,project,item.id()).status());
  items.assign(actor,project,item.id(),3,stranger);assertThrows(WorkItemConflictException.class,()->service.acknowledge(developer,project,item.id(),2,request));assertFalse(service.current(other,project,item.id()).acknowledged());items.assign(actor,project,item.id(),4,user);assertFalse(service.current(developer,project,item.id()).acknowledged());assertEquals(5L,service.current(developer,project,item.id()).assignmentVersion());assertThrows(RuntimeException.class,()->service.acknowledge(developer,project,item.id(),5,request));access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->service.current(developer,project,item.id()));assertThrows(ProjectAccessDeniedException.class,()->service.acknowledge(developer,project,item.id(),5,UUID.randomUUID()));
 }
 @Test void simultaneousRetriesWriteOneConfirmationAndMissingHistoryIsUnknown() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);var tenant=new TenantId("concurrent");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("iss","user",true);var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));var items=new JdbcWorkItemService(ds,access,(s,p)->true);var service=new WorkItemAcknowledgementService(ds,access);var item=items.create(actor,new CreateWorkItemCommand(project,"并发任务"));items.assign(actor,project,item.id(),1,user);var id=UUID.randomUUID();var pool=java.util.concurrent.Executors.newFixedThreadPool(2);try{var barrier=new java.util.concurrent.CountDownLatch(1);var a=pool.submit(()->{barrier.await();return service.acknowledge(actor,project,item.id(),2,id);});var b=pool.submit(()->{barrier.await();return service.acknowledge(actor,project,item.id(),2,id);});barrier.countDown();assertEquals(a.get(),b.get());}finally{pool.shutdownNow();}var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM work_item_acknowledgements WHERE item_id=?",Long.class,item.id().value().toString()));var legacy=items.create(actor,new CreateWorkItemCommand(project,"历史任务"));items.assign(actor,project,legacy.id(),1,user);jdbc.update("DELETE FROM work_item_assignment_history WHERE tenant_id=? AND project_id=? AND item_id=?",tenant.value(),project.localId(),legacy.id().value().toString());assertNull(service.current(actor,project,legacy.id()).acknowledged());assertThrows(WorkItemConflictException.class,()->service.acknowledge(actor,project,legacy.id(),2,UUID.randomUUID()));
 }

 @Test void batchReturnsOnlyCurrentAssigneeAndPreservesUnknownHistory() {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
  var tenant=new TenantId("batch");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("iss","user",true);var other=new SubjectRef("other","user",true);var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));
  var items=new JdbcWorkItemService(ds,access,(s,p)->true);var service=new WorkItemAcknowledgementService(ds,access);
  var pending=items.create(actor,new CreateWorkItemCommand(project,"待接手"));items.assign(actor,project,pending.id(),1,user);
  var accepted=items.create(actor,new CreateWorkItemCommand(project,"已接手"));items.assign(actor,project,accepted.id(),1,user);service.acknowledge(actor,project,accepted.id(),2,UUID.randomUUID());
  var legacy=items.create(actor,new CreateWorkItemCommand(project,"历史数据"));items.assign(actor,project,legacy.id(),1,user);new org.springframework.jdbc.core.JdbcTemplate(ds).update("DELETE FROM work_item_assignment_history WHERE tenant_id=? AND project_id=? AND item_id=?",tenant.value(),project.localId(),legacy.id().value().toString());
  var reassigned=items.create(actor,new CreateWorkItemCommand(project,"已转派"));items.assign(actor,project,reassigned.id(),1,other);
  var states=service.currentForAssignee(actor,project,List.of(pending.id().value(),accepted.id().value(),legacy.id().value(),reassigned.id().value(),UUID.randomUUID()));
  assertEquals(false,states.get(pending.id().value()).acknowledged());assertEquals(true,states.get(accepted.id().value()).acknowledged());assertNull(states.get(legacy.id().value()).acknowledged());assertFalse(states.containsKey(reassigned.id().value()));assertEquals(3,states.size());
  access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->service.currentForAssignee(actor,project,List.of(pending.id().value())));
 }

 @Test void historyPaginatesConfirmedAssignmentsAndRequiresCurrentProjectAccess(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);var tenant=new TenantId("history");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("iss","user",true);var other=new SubjectRef("iss","other",true);var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));var items=new JdbcWorkItemService(ds,access,(s,p)->true);var service=new WorkItemAcknowledgementService(ds,access);var item=items.create(actor,new CreateWorkItemCommand(project,"任务"));items.assign(actor,project,item.id(),1,user);service.acknowledge(actor,project,item.id(),2,UUID.randomUUID());items.assign(actor,project,item.id(),3,other);items.assign(actor,project,item.id(),4,user);service.acknowledge(actor,project,item.id(),5,UUID.randomUUID());
  var first=service.history(actor,project,item.id(),null,1);assertEquals(1,first.items().size());assertEquals(5,first.items().getFirst().assignmentVersion());assertEquals("user",first.items().getFirst().actorSubject());assertNotNull(first.items().getFirst().acknowledgedAt());assertEquals(5,first.nextBefore());var second=service.history(actor,project,item.id(),first.nextBefore(),1);assertEquals(2,second.items().getFirst().assignmentVersion());assertNull(second.nextBefore());assertThrows(IllegalArgumentException.class,()->service.history(actor,project,item.id(),null,0));access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->service.history(actor,project,item.id(),null,20));
 }

}
