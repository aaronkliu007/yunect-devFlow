package com.yunect.devflow.time.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.time.api.*;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.workitem.internal.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class JdbcTimeEntryServiceTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("time_test").withUsername("time_test").withPassword("test_password");
    @Test void personalProjectHintsIncludeVoidedEntriesAndEnforceCandidateAccess(){
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);TimeSchemaMigrator.migrate(ds);
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("time-hints");var p=new ProjectRef(tenant,"p");var empty=new ProjectRef(tenant,"empty");var other=new ProjectRef(tenant,"other");
        var user=new SubjectRef("issuer","user",true);var stranger=new SubjectRef("issuer","stranger",true);var actor=new TrustedRequestContext(user,tenant,"a");var otherActor=new TrustedRequestContext(stranger,tenant,"b");
        for(var project:java.util.List.of(p,empty,other))access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.LOG_TIME,ProjectAction.CREATE_WORK_ITEM));
        access.grant(stranger,empty,Set.of(ProjectAction.VIEW,ProjectAction.LOG_TIME,ProjectAction.CREATE_WORK_ITEM));
        var items=new JdbcWorkItemService(ds,access);var entries=new JdbcTimeEntryService(ds,access,items);var item=items.create(actor,new CreateWorkItemCommand(p,"任务"));var id=UUID.randomUUID();
        entries.record(actor,p,new TimeEntryCommand(id,item.id(),LocalDate.of(2026,11,19),BigDecimal.ONE,"研发",""));entries.voidEntry(actor,p,id,1,"重复");
        var otherItem=items.create(otherActor,new CreateWorkItemCommand(empty,"别人的任务"));entries.record(otherActor,empty,new TimeEntryCommand(UUID.randomUUID(),otherItem.id(),LocalDate.of(2026,11,19),BigDecimal.ONE,"研发",""));
        var sameFoldedName=new SubjectRef("issuer","USER",true);var sameFoldedActor=new TrustedRequestContext(sameFoldedName,tenant,"c");access.grant(sameFoldedName,empty,Set.of(ProjectAction.VIEW,ProjectAction.LOG_TIME,ProjectAction.CREATE_WORK_ITEM));
        var caseItem=items.create(sameFoldedActor,new CreateWorkItemCommand(empty,"大小写不同的成员"));entries.record(sameFoldedActor,empty,new TimeEntryCommand(UUID.randomUUID(),caseItem.id(),LocalDate.of(2026,11,19),BigDecimal.ONE,"研发",""));
        assertEquals(Set.of(p),entries.personalProjectHints(actor,java.util.List.of(p,empty)).projects());assertTrue(entries.personalProjectHints(actor,java.util.List.of()).projects().isEmpty());
        var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);
        for(int round=0;round<11;round++)jdbc.update("INSERT INTO time_entries (entry_key,tenant_id,project_id,actor_issuer,actor_subject,entry_id,item_id,work_date,hours,activity,description,original_work_date,original_hours,original_activity,original_description,created_at) SELECT SHA2(CONCAT(entry_key,?),256),tenant_id,project_id,actor_issuer,CONCAT('other-',SUBSTRING(entry_key,1,16)),entry_id,item_id,work_date,hours,activity,description,original_work_date,original_hours,original_activity,original_description,created_at FROM time_entries WHERE tenant_id=?",round,tenant.value());
        jdbc.execute("ANALYZE TABLE time_entries");
        var plan=jdbc.queryForMap("EXPLAIN SELECT DISTINCT project_id FROM time_entries WHERE BINARY tenant_id=BINARY ? AND BINARY actor_issuer=BINARY ? AND BINARY actor_subject=BINARY ? AND BINARY project_id IN (?,?) AND tenant_id=? AND actor_issuer=? AND actor_subject=?",tenant.value(),user.issuer(),user.subject(),p.localId(),empty.localId(),tenant.value(),user.issuer(),user.subject());
        assertEquals("time_entry_person_lookup",plan.get("key"),plan.toString());assertEquals(Set.of(p),entries.personalProjectHints(actor,java.util.List.of(p,empty)).projects());
        assertThrows(IllegalArgumentException.class,()->entries.personalProjectHints(actor,java.util.List.of(p,p)));
        assertThrows(IllegalArgumentException.class,()->entries.personalProjectHints(actor,java.util.List.of(new ProjectRef(new TenantId("another"),"p"))));
        access.revoke(user,empty);assertThrows(ProjectAccessDeniedException.class,()->entries.personalProjectHints(actor,java.util.List.of(p,empty)));
    }
    @Test void lockedPeriodProtectsBothDatesAndAllowsAuthorizedRetryAfterLock(){
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);TimeSchemaMigrator.migrate(ds);var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("time-lock");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var user=new SubjectRef("issuer","user",true);var manager=new SubjectRef("issuer","manager",true);var actor=new TrustedRequestContext(user,tenant,"a");var admin=new TrustedRequestContext(manager,tenant,"m");access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.LOG_TIME,ProjectAction.CREATE_WORK_ITEM));access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.VIEW_PROJECT_TIME,ProjectAction.MANAGE_PROJECT_TIME));access.grant(manager,other,Set.of(ProjectAction.VIEW,ProjectAction.VIEW_PROJECT_TIME,ProjectAction.MANAGE_PROJECT_TIME));var items=new JdbcWorkItemService(ds,access);var item=items.create(actor,new CreateWorkItemCommand(project,"任务"));var entries=new JdbcTimeEntryService(ds,access,items);var locks=new JdbcTimePeriodLock(ds,access);var lockedDate=LocalDate.of(2026,11,19);var next=lockedDate.plusDays(1);var id=UUID.randomUUID();var original=new TimeEntryCommand(id,item.id(),lockedDate,BigDecimal.ONE,"研发","");entries.record(actor,project,original);var changeId=UUID.randomUUID();var edit=new TimeEntryCorrection(lockedDate,BigDecimal.TWO,"研发","","核对");var changed=entries.correctWithRequest(actor,project,id,1,edit,changeId);
        var request=UUID.randomUUID();assertEquals(1,locks.update(admin,project,0,request,lockedDate,"结算"));assertEquals(1,locks.update(admin,project,0,request,lockedDate,"结算"));assertEquals(changed,entries.correctWithRequest(actor,project,id,1,edit,changeId));assertEquals(changed,entries.record(actor,project,original));assertThrows(TimePeriodLockedException.class,()->entries.record(actor,project,new TimeEntryCommand(UUID.randomUUID(),item.id(),lockedDate,BigDecimal.ONE,"研发","")));assertThrows(TimePeriodLockedException.class,()->entries.correct(actor,project,id,2,new TimeEntryCorrection(next,BigDecimal.ONE,"研发","","调整")));assertThrows(TimePeriodLockedException.class,()->entries.voidEntry(actor,project,id,2,"重复"));var later=entries.record(actor,project,new TimeEntryCommand(UUID.randomUUID(),item.id(),next,BigDecimal.ONE,"研发",""));assertThrows(TimePeriodLockedException.class,()->entries.correct(actor,project,later.id(),1,new TimeEntryCorrection(lockedDate,BigDecimal.ONE,"研发","","调整")));assertNull(locks.get(admin,other).lockedThrough());assertThrows(ProjectAccessDeniedException.class,()->locks.update(actor,project,1,UUID.randomUUID(),null,"解锁"));assertEquals(2,locks.update(admin,project,1,UUID.randomUUID(),null,"经批准解锁"));assertEquals(3,entries.correct(actor,project,id,2,new TimeEntryCorrection(next,BigDecimal.ONE,"研发","","调整")).version());assertEquals(2,locks.history(admin,project,10).size());
    }
    @Test void concurrentCloseAndRegistrationSerializeAtProjectBoundary() throws Exception {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);TimeSchemaMigrator.migrate(ds);var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("time-lock-race");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("issuer","user",true);var manager=new SubjectRef("issuer","manager",true);var actor=new TrustedRequestContext(user,tenant,"a");var admin=new TrustedRequestContext(manager,tenant,"m");access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.LOG_TIME,ProjectAction.CREATE_WORK_ITEM));access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.VIEW_PROJECT_TIME,ProjectAction.MANAGE_PROJECT_TIME));var items=new JdbcWorkItemService(ds,access);var item=items.create(actor,new CreateWorkItemCommand(project,"任务"));var entries=new JdbcTimeEntryService(ds,access,items);var locks=new JdbcTimePeriodLock(ds,access);var date=LocalDate.of(2026,11,19);var gate=new java.util.concurrent.CountDownLatch(1);var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try{var registration=pool.submit(()->{gate.await();try{entries.record(actor,project,new TimeEntryCommand(UUID.randomUUID(),item.id(),date,BigDecimal.ONE,"研发",""));return true;}catch(TimePeriodLockedException e){return false;}});var closing=pool.submit(()->{gate.await();return locks.update(admin,project,0,UUID.randomUUID(),date,"结算");});gate.countDown();boolean created=registration.get();assertEquals(1,closing.get());assertEquals(created?1:0,entries.mine(actor,project).size());assertThrows(TimePeriodLockedException.class,()->entries.record(actor,project,new TimeEntryCommand(UUID.randomUUID(),item.id(),date,BigDecimal.ONE,"研发","")));}finally{pool.shutdownNow();}
    }
    @Test void approvalsPinEntryVersionAndRequireSeparateAuthorizedReviewer(){
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);TimeSchemaMigrator.migrate(ds);var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("time-approval");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("issuer","user",true);var manager=new SubjectRef("issuer","manager",true);var actor=new TrustedRequestContext(user,tenant,"a");var admin=new TrustedRequestContext(manager,tenant,"m");access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.LOG_TIME,ProjectAction.CREATE_WORK_ITEM,ProjectAction.VIEW_PROJECT_TIME,ProjectAction.MANAGE_PROJECT_TIME));access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.VIEW_PROJECT_TIME,ProjectAction.MANAGE_PROJECT_TIME));var items=new JdbcWorkItemService(ds,access);var item=items.create(actor,new CreateWorkItemCommand(project,"任务"));var entries=new JdbcTimeEntryService(ds,access,items);var approvals=new JdbcTimeApproval(ds,access);var date=LocalDate.of(2026,11,19);var id=UUID.randomUUID();entries.record(actor,project,new TimeEntryCommand(id,item.id(),date,BigDecimal.ONE,"研发",""));var request=UUID.randomUUID();var submitted=approvals.transition(actor,project,id,"issuer","user",1,0,request,"SUBMIT","");assertEquals("SUBMITTED",submitted.status());assertEquals(submitted,approvals.transition(actor,project,id,"issuer","user",1,0,request,"SUBMIT",""));assertThrows(TimeApprovalLockedException.class,()->entries.correct(actor,project,id,1,new TimeEntryCorrection(date,BigDecimal.TWO,"研发","","更正")));assertThrows(ProjectAccessDeniedException.class,()->approvals.transition(actor,project,id,"issuer","user",1,1,UUID.randomUUID(),"APPROVE",""));var returned=approvals.transition(admin,project,id,"issuer","user",1,1,UUID.randomUUID(),"RETURN","请补充说明");assertEquals("RETURNED",returned.status());entries.correct(actor,project,id,1,new TimeEntryCorrection(date,BigDecimal.TWO,"研发","补充","更正"));assertThrows(TimeEntryConflictException.class,()->approvals.transition(actor,project,id,"issuer","user",1,2,UUID.randomUUID(),"SUBMIT",""));var again=approvals.transition(actor,project,id,"issuer","user",2,2,UUID.randomUUID(),"SUBMIT","");assertEquals("SUBMITTED",again.status());assertEquals("APPROVED",approvals.transition(admin,project,id,"issuer","user",2,3,UUID.randomUUID(),"APPROVE","").status());assertThrows(TimeApprovalLockedException.class,()->entries.voidEntry(actor,project,id,2,"重复"));assertEquals("RETURNED",approvals.transition(admin,project,id,"issuer","user",2,4,UUID.randomUUID(),"REVOKE","需复核").status());assertEquals("需复核",approvals.ownStates(actor,project,java.util.List.of(id)).get(id).returnReason());assertEquals(5,approvals.history(admin,project,id,"issuer","user",10).size());var firstPage=approvals.history(admin,project,id,"issuer","user",2,null);assertEquals(java.util.List.of(5L,4L),firstPage.stream().map(JdbcTimeApproval.Event::revision).toList());var secondPage=approvals.history(admin,project,id,"issuer","user",2,4L);assertEquals(java.util.List.of(3L,2L),secondPage.stream().map(JdbcTimeApproval.Event::revision).toList());assertEquals(1,approvals.history(actor,project,id,"issuer","user",2,2L).size());assertThrows(IllegalArgumentException.class,()->approvals.history(admin,project,id,"issuer","user",2,0L));access.revoke(manager,project);assertThrows(ProjectAccessDeniedException.class,()->approvals.history(admin,project,id,"issuer","user",2,4L));
    }
    @Test void unknownApprovalStatesNeverAllowChangingTheEntry(){
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);TimeSchemaMigrator.migrate(ds);var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("time-unknown-approval");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("issuer","user",true);var actor=new TrustedRequestContext(user,tenant,"a");access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.LOG_TIME,ProjectAction.CREATE_WORK_ITEM));var items=new JdbcWorkItemService(ds,access);var item=items.create(actor,new CreateWorkItemCommand(project,"任务"));var entries=new JdbcTimeEntryService(ds,access,items);var date=LocalDate.of(2026,11,19);var id=UUID.randomUUID();entries.record(actor,project,new TimeEntryCommand(id,item.id(),date,BigDecimal.ONE,"研发",""));new org.springframework.jdbc.core.JdbcTemplate(ds).update("INSERT INTO time_entry_approvals VALUES (?,?,?,?)",JdbcTimeEntryService.key(project,"issuer","user",id),"UNKNOWN",1,1);assertThrows(TimeApprovalLockedException.class,()->entries.voidEntry(actor,project,id,1,"重复"));
    }
    @Test void approvalReadReturnsCurrentVersionAndEnforcesEntryOwnerScope(){
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);TimeSchemaMigrator.migrate(ds);var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("time-approval-read");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("issuer","user",true);var viewer=new SubjectRef("issuer","viewer",true);var manager=new SubjectRef("issuer","manager",true);var actor=new TrustedRequestContext(user,tenant,"a");var stranger=new TrustedRequestContext(viewer,tenant,"v");var admin=new TrustedRequestContext(manager,tenant,"m");access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.LOG_TIME,ProjectAction.CREATE_WORK_ITEM));access.grant(viewer,project,Set.of(ProjectAction.VIEW));access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.VIEW_PROJECT_TIME,ProjectAction.MANAGE_PROJECT_TIME));var items=new JdbcWorkItemService(ds,access);var item=items.create(actor,new CreateWorkItemCommand(project,"任务"));var entries=new JdbcTimeEntryService(ds,access,items);var approvals=new JdbcTimeApproval(ds,access);var date=LocalDate.of(2026,11,19);var id=UUID.randomUUID();entries.record(actor,project,new TimeEntryCommand(id,item.id(),date,BigDecimal.ONE,"研发",""));assertEquals(new JdbcTimeApproval.State("DRAFT",0,1),approvals.get(actor,project,id,"issuer","user"));assertThrows(ProjectAccessDeniedException.class,()->approvals.get(stranger,project,id,"issuer","user"));approvals.transition(actor,project,id,"issuer","user",1,0,UUID.randomUUID(),"SUBMIT","");approvals.transition(admin,project,id,"issuer","user",1,1,UUID.randomUUID(),"RETURN","核对");entries.correct(actor,project,id,1,new TimeEntryCorrection(date,BigDecimal.TWO,"研发","","核对"));assertEquals(new JdbcTimeApproval.State("RETURNED",2,2),approvals.get(admin,project,id,"issuer","user"));assertEquals(new JdbcTimeApproval.OwnState("RETURNED",2,2,"核对"),approvals.ownStates(actor,project,java.util.List.of(id)).get(id));assertTrue(approvals.ownStates(stranger,project,java.util.List.of(id)).isEmpty());assertThrows(IllegalArgumentException.class,()->approvals.ownStates(actor,project,java.util.List.of(id,id)));access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->approvals.ownStates(actor,project,java.util.List.of(id)));
    }
    @Test void pendingApprovalsAreScopedPagedAndExcludeReviewerOwnEntries(){
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);TimeSchemaMigrator.migrate(ds);var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("approval-queue");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var member=new SubjectRef("issuer","member",true);var manager=new SubjectRef("issuer","manager",true);var viewer=new SubjectRef("issuer","viewer",true);var actor=new TrustedRequestContext(member,tenant,"a");var admin=new TrustedRequestContext(manager,tenant,"m");var reader=new TrustedRequestContext(viewer,tenant,"v");access.grant(member,project,Set.of(ProjectAction.VIEW,ProjectAction.LOG_TIME,ProjectAction.CREATE_WORK_ITEM));access.grant(member,other,Set.of(ProjectAction.VIEW,ProjectAction.LOG_TIME,ProjectAction.CREATE_WORK_ITEM));access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.LOG_TIME,ProjectAction.VIEW_PROJECT_TIME,ProjectAction.MANAGE_PROJECT_TIME));access.grant(viewer,project,Set.of(ProjectAction.VIEW,ProjectAction.VIEW_PROJECT_TIME));var items=new JdbcWorkItemService(ds,access);var item=items.create(actor,new CreateWorkItemCommand(project,"任务"));var otherItem=items.create(actor,new CreateWorkItemCommand(other,"其他"));var entries=new JdbcTimeEntryService(ds,access,items);var approval=new JdbcTimeApproval(ds,access);var date=LocalDate.of(2026,11,19);
        for(int i=0;i<3;i++){var id=UUID.randomUUID();entries.record(actor,project,new TimeEntryCommand(id,item.id(),date,BigDecimal.ONE,"研发",""));approval.transition(actor,project,id,"issuer","member",1,0,UUID.randomUUID(),"SUBMIT","");}var self=UUID.randomUUID();entries.record(admin,project,new TimeEntryCommand(self,item.id(),date,BigDecimal.ONE,"管理",""));approval.transition(admin,project,self,"issuer","manager",1,0,UUID.randomUUID(),"SUBMIT","");var outside=UUID.randomUUID();entries.record(actor,other,new TimeEntryCommand(outside,otherItem.id(),date,BigDecimal.ONE,"研发",""));approval.transition(actor,other,outside,"issuer","member",1,0,UUID.randomUUID(),"SUBMIT","");
        var first=approval.pending(admin,project,null,2);assertEquals(2,first.items().size());assertNotNull(first.nextCursor());assertTrue(first.items().stream().allMatch(row->row.actorSubject().equals("member")));var second=approval.pending(admin,project,first.nextCursor(),2);assertEquals(1,second.items().size());assertNull(second.nextCursor());assertThrows(ProjectAccessDeniedException.class,()->approval.pending(reader,project,null,2));assertThrows(IllegalArgumentException.class,()->approval.pending(admin,project,"invalid",2));
    }
    @Test void correctionAndVoidCanBeRetriedWithoutDuplicateAudit() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);TimeSchemaMigrator.migrate(ds);var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("time-change-retry");var project=new ProjectRef(tenant,"p");var subject=new SubjectRef("issuer","alice",true);var actor=new TrustedRequestContext(subject,tenant,"r");access.grant(subject,project,Set.of(ProjectAction.VIEW,ProjectAction.LOG_TIME,ProjectAction.CREATE_WORK_ITEM));
        var items=new JdbcWorkItemService(ds,access);var item=items.create(actor,new CreateWorkItemCommand(project,"任务"));var service=new JdbcTimeEntryService(ds,access,items);var date=LocalDate.of(2026,11,19);var id=UUID.randomUUID();service.record(actor,project,new TimeEntryCommand(id,item.id(),date,BigDecimal.ONE,"研发",""));
        var request=UUID.randomUUID();var edit=new TimeEntryCorrection(date,BigDecimal.TWO,"研发","修改","核对");var changed=service.correctWithRequest(actor,project,id,1,edit,request);assertEquals(changed,service.correctWithRequest(actor,project,id,1,edit,request));assertThrows(TimeEntryConflictException.class,()->service.correctWithRequest(actor,project,id,1,new TimeEntryCorrection(date,BigDecimal.ONE,"研发","修改","核对"),request));assertEquals(1,service.history(actor,project,id).size());
        var voidRequest=UUID.randomUUID();var voided=service.voidWithRequest(actor,project,id,2,"重复",voidRequest);assertEquals(voided,service.voidWithRequest(actor,project,id,2,"重复",voidRequest));assertEquals(2,service.history(actor,project,id).size());assertThrows(TimeEntryConflictException.class,()->service.voidWithRequest(actor,project,id,2,"不一致",voidRequest));
        access.revoke(subject,project);assertThrows(ProjectAccessDeniedException.class,()->service.voidWithRequest(actor,project,id,2,"重复",voidRequest));
    }
    @Test void managedCorrectionRetryRequiresCurrentManagerPermission() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);TimeSchemaMigrator.migrate(ds);var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("managed-change-retry");var project=new ProjectRef(tenant,"p");var member=new SubjectRef("issuer","member",true);var manager=new SubjectRef("issuer","manager",true);var author=new TrustedRequestContext(member,tenant,"author");var actor=new TrustedRequestContext(manager,tenant,"manager");access.grant(member,project,Set.of(ProjectAction.VIEW,ProjectAction.LOG_TIME,ProjectAction.CREATE_WORK_ITEM));access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.VIEW_PROJECT_TIME,ProjectAction.MANAGE_PROJECT_TIME));var items=new JdbcWorkItemService(ds,access);var item=items.create(author,new CreateWorkItemCommand(project,"任务"));var service=new JdbcTimeEntryService(ds,access,items);var date=LocalDate.of(2026,11,19);var id=UUID.randomUUID();service.record(author,project,new TimeEntryCommand(id,item.id(),date,BigDecimal.ONE,"研发",""));var edit=new TimeEntryCorrection(date,BigDecimal.TWO,"研发","","核对");var request=UUID.randomUUID();var changed=service.correctProjectWithRequest(actor,project,id,"issuer","member",1,edit,request);assertEquals(changed,service.correctProjectWithRequest(actor,project,id,"issuer","member",1,edit,request));assertEquals(1,service.projectHistory(actor,project,id,"issuer","member").size());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.VIEW_PROJECT_TIME));assertThrows(ProjectAccessDeniedException.class,()->service.correctProjectWithRequest(actor,project,id,"issuer","member",1,edit,request));
    }
    @Test void strictActivityPolicyRejectsUnknownNewValuesButPreservesHistoricalCorrectionsAndRetries() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);TimeSchemaMigrator.migrate(ds);
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("strict-activity");var project=new ProjectRef(tenant,"p");var alice=new SubjectRef("issuer","alice",true);var actor=new TrustedRequestContext(alice,tenant,"r");access.grant(alice,project,Set.of(ProjectAction.VIEW,ProjectAction.LOG_TIME,ProjectAction.CREATE_WORK_ITEM,ProjectAction.MANAGE_PROJECT));
        var items=new JdbcWorkItemService(ds,access);var item=items.create(actor,new CreateWorkItemCommand(project,"任务"));var entries=new JdbcTimeEntryService(ds,access,items);var types=new JdbcTimeActivityDirectory(ds,access);var date=LocalDate.of(2026,11,19);var id=UUID.randomUUID();
        var original=new TimeEntryCommand(id,item.id(),date,BigDecimal.ONE,"历史类别","");entries.record(actor,project,original);
        var activity=types.create(actor,project,UUID.randomUUID(),"研发");types.setStrict(actor,project,0,true);
        assertThrows(IllegalArgumentException.class,()->entries.record(actor,project,new TimeEntryCommand(UUID.randomUUID(),item.id(),date,BigDecimal.ONE,"自由输入","")));
        assertEquals(1,entries.record(actor,project,original).version());
        assertEquals("历史类别",entries.correct(actor,project,id,1,new TimeEntryCorrection(date,BigDecimal.TWO,"历史类别","","更正" )).activity());
        assertThrows(IllegalArgumentException.class,()->entries.correct(actor,project,id,2,new TimeEntryCorrection(date,BigDecimal.ONE,"其他","","更正")));
        var registered=entries.record(actor,project,new TimeEntryCommand(UUID.randomUUID(),item.id(),date,BigDecimal.ONE,"研发",""));types.create(actor,project,UUID.randomUUID(),"测试");types.setActive(actor,project,activity.id(),activity.version(),false);
        assertThrows(IllegalArgumentException.class,()->entries.record(actor,project,new TimeEntryCommand(UUID.randomUUID(),item.id(),date,BigDecimal.ONE,"研发","")));
        assertEquals("研发",entries.correct(actor,project,registered.id(),1,new TimeEntryCorrection(date,BigDecimal.TWO,"研发","","更正")).activity());
    }
    @Test void activityAndActiveFiltersApplyBeforePagingAndToSummary() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);TimeSchemaMigrator.migrate(ds);
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("activity-filter");var project=new ProjectRef(tenant,"p");var alice=new SubjectRef("issuer","alice",true);var actor=new TrustedRequestContext(alice,tenant,"r");access.grant(alice,project,Set.of(ProjectAction.VIEW,ProjectAction.LOG_TIME,ProjectAction.CREATE_WORK_ITEM,ProjectAction.VIEW_PROJECT_TIME));
        var items=new JdbcWorkItemService(ds,access);var item=items.create(actor,new CreateWorkItemCommand(project,"任务"));var service=new JdbcTimeEntryService(ds,access,items);var date=LocalDate.of(2026,11,19);
        for(int i=0;i<2;i++)service.record(actor,project,new TimeEntryCommand(UUID.randomUUID(),item.id(),date,BigDecimal.ONE,"研发",""));var deleted=UUID.randomUUID();service.record(actor,project,new TimeEntryCommand(deleted,item.id(),date,BigDecimal.TWO,"研发",""));service.voidEntry(actor,project,deleted,1,"重复");service.record(actor,project,new TimeEntryCommand(UUID.randomUUID(),item.id(),date,BigDecimal.TWO,"测试",""));
        var filter=new TimeEntryFilter(date,date,null,null,null,"研发",true);var first=service.projectPage(actor,project,filter,null,1);assertEquals(1,first.items().size());assertNotNull(first.nextCursor());assertEquals(1,service.projectPage(actor,project,filter,first.nextCursor(),1).items().size());assertEquals(2,service.summary(actor,project,filter).entryCount());assertEquals(new BigDecimal("2.00"),service.summary(actor,project,filter).hours());assertThrows(IllegalArgumentException.class,()->service.projectPage(actor,project,new TimeEntryFilter(date,date,null,null,null,"测试",true),first.nextCursor(),1));
        var voidedFilter=new TimeEntryFilter(date,date,null,null,null,"研发",false,true);var onlyVoided=service.myPage(actor,project,voidedFilter,null,1);assertEquals(1,onlyVoided.items().size());assertEquals(deleted,onlyVoided.items().getFirst().entry().id());assertNull(onlyVoided.nextCursor());assertThrows(IllegalArgumentException.class,()->new TimeEntryFilter(date,date,null,null,null,null,true,true));assertThrows(IllegalArgumentException.class,()->service.myPage(actor,project,voidedFilter,first.nextCursor(),1));
        assertEquals(3,service.projectPage(actor,project,new TimeEntryFilter(date,date,null,null,null,"研发",false),null,10).items().size());access.revoke(alice,project);assertThrows(ProjectAccessDeniedException.class,()->service.projectPage(actor,project,filter,null,10));
    }
    @Test void upgradePreservesOriginalTimeEntryAndItsIdempotentRetry() {
        try (var oldDb = new MySQLContainer("mysql:8.4.13").withDatabaseName("time_upgrade").withUsername("time_upgrade").withPassword("test_password")) {
            oldDb.start(); var ds = new DriverManagerDataSource(oldDb.getJdbcUrl(), oldDb.getUsername(), oldDb.getPassword());
            WorkItemSchemaMigrator.migrate(ds);
            org.flywaydb.core.Flyway.configure().dataSource(ds).locations("classpath:db/migration/time").table("flyway_time_schema_history").baselineOnMigrate(true).baselineVersion("0").target("1").load().migrate();
            var access = new InMemoryProjectAccessService(new TenantBoundaryGuard()); var tenant = new TenantId("upgrade"); var project = new ProjectRef(tenant, "p");
            var alice = new SubjectRef("issuer", "alice", true); var ctx = new TrustedRequestContext(alice, tenant, "req");
            access.grant(alice, project, Set.of(ProjectAction.VIEW, ProjectAction.LOG_TIME, ProjectAction.CREATE_WORK_ITEM));
            var items = new JdbcWorkItemService(ds, access); var item = items.create(ctx, new CreateWorkItemCommand(project, "原有任务"));
            var id = UUID.randomUUID(); var date = LocalDate.of(2026, 11, 19);
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            for (String value : java.util.List.of(tenant.value(), project.localId(), alice.issuer(), alice.subject(), id.toString())) { var bytes = value.getBytes(java.nio.charset.StandardCharsets.UTF_8); digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array()); digest.update(bytes); }
            var key = java.util.HexFormat.of().formatHex(digest.digest());
            new org.springframework.jdbc.core.JdbcTemplate(ds).update("INSERT INTO time_entries VALUES (?,?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))", key, tenant.value(), project.localId(), alice.issuer(), alice.subject(), id.toString(), item.id().value().toString(), date, new BigDecimal("1.50"), "研发", "原数据");
            TimeSchemaMigrator.migrate(ds);
            var service = new JdbcTimeEntryService(ds, access, items); var initial = new TimeEntryCommand(id, item.id(), date, new BigDecimal("1.50"), "研发", "原数据");
            assertEquals(1, service.record(ctx, project, initial).version());
            service.correct(ctx, project, id, 1, new TimeEntryCorrection(date, BigDecimal.TWO, "研发", "修改", "补充"));
            assertEquals(2, service.record(ctx, project, initial).version());
        } catch (java.security.NoSuchAlgorithmException ex) { throw new AssertionError(ex); }
    }
    @Test void pagesAndSummaryRespectProjectScopeAndExplicitManagerPermission() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds); TimeSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard()); var tenant = new TenantId("time-report");
        var project = new ProjectRef(tenant, "p"); var alice = new SubjectRef("issuer", "alice", true); var bob = new SubjectRef("issuer", "bob", true);
        var ca = new TrustedRequestContext(alice, tenant, "a"); var cb = new TrustedRequestContext(bob, tenant, "b");
        access.grant(alice, project, Set.of(ProjectAction.VIEW, ProjectAction.LOG_TIME, ProjectAction.CREATE_WORK_ITEM));
        access.grant(bob, project, Set.of(ProjectAction.VIEW, ProjectAction.LOG_TIME));
        var items = new JdbcWorkItemService(ds, access); var item = items.create(ca, new CreateWorkItemCommand(project, "任务"));
        var service = new JdbcTimeEntryService(ds, access, items); var date = LocalDate.of(2026, 11, 19);
        for (int i = 0; i < 3; i++) service.record(ca, project, new TimeEntryCommand(UUID.randomUUID(), item.id(), date, BigDecimal.ONE, "研发", ""));
        var id = UUID.randomUUID(); service.record(cb, project, new TimeEntryCommand(id, item.id(), date, BigDecimal.TWO, "测试", ""));
        assertThrows(ProjectAccessDeniedException.class, () -> service.correctProject(ca, project, id, "issuer", "bob", 1, new TimeEntryCorrection(date, new BigDecimal("2.50"), "测试", "", "负责人核实")));
        var filter = new TimeEntryFilter(date, date, null, null, null);
        assertThrows(ProjectAccessDeniedException.class, () -> service.projectPage(ca, project, filter, null, 2));
        assertThrows(ProjectAccessDeniedException.class, () -> service.summary(ca, project, filter));
        assertThrows(ProjectAccessDeniedException.class, () -> service.totalHours(ca, project, filter));
        var page = service.myPage(ca, project, filter, null, 2);
        assertEquals(2, page.items().size()); assertNotNull(page.nextCursor());
        assertEquals(1, service.myPage(ca, project, filter, page.nextCursor(), 2).items().size());
        assertThrows(IllegalArgumentException.class, () -> service.myPage(cb, project, filter, page.nextCursor(), 2));
        access.grant(alice, project, Set.of(ProjectAction.VIEW, ProjectAction.LOG_TIME, ProjectAction.CREATE_WORK_ITEM, ProjectAction.VIEW_PROJECT_TIME, ProjectAction.MANAGE_PROJECT_TIME));
        assertEquals(4, service.summary(ca, project, filter).entryCount());
        assertEquals(new BigDecimal("5.00"), service.summary(ca, project, filter).hours());
        assertEquals(new BigDecimal("5.00"), service.totalHours(ca, project, filter));
        var adjusted = service.correctProject(ca, project, id, "issuer", "bob", 1, new TimeEntryCorrection(date, new BigDecimal("2.50"), "测试", "", "负责人核实"));
        assertEquals(2, adjusted.version()); assertEquals("alice", service.projectHistory(ca, project, id, "issuer", "bob").getFirst().actorSubject());
        assertEquals(new BigDecimal("5.50"), service.summary(ca, project, filter).workItems().getFirst().hours());
        assertEquals(2, service.summary(ca, project, filter).activities().size());
        assertEquals(new BigDecimal("2.50"), service.summary(ca, project, new TimeEntryFilter(date, date, item.id().value(), "issuer", "bob")).hours());
        assertEquals(new BigDecimal("2.50"), service.totalHours(ca, project, new TimeEntryFilter(date, date, item.id().value(), "issuer", "bob")));
        assertEquals(1, service.projectPage(ca, project, new TimeEntryFilter(date, date, item.id().value(), "issuer", "bob"), null, 10).items().size());
        assertThrows(IllegalArgumentException.class, () -> new TimeEntryFilter(date.plusDays(1), date, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new TimeEntryFilter(date, date, null, "issuer", null));
        service.voidProject(ca, project, id, "issuer", "bob", 2, "重复");
        assertEquals("重复", service.projectHistory(ca, project, id, "issuer", "bob").getLast().reason());
        assertThrows(ProjectAccessDeniedException.class, () -> service.projectHistory(cb, project, id, "issuer", "bob"));
        assertEquals(3, service.summary(ca, project, filter).entryCount());
        assertEquals(new BigDecimal("3.00"), service.summary(ca, project, filter).hours());
        assertEquals(new BigDecimal("3.00"), service.totalHours(ca, project, filter));
        assertEquals(0, service.totalHours(ca, project, new TimeEntryFilter(date.plusDays(1), date.plusDays(1), null, null, null)).compareTo(BigDecimal.ZERO));
        assertEquals(2, service.projectPage(ca, project, filter, null, 2).items().size());
        access.revoke(alice, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.summary(ca, project, filter));
        assertThrows(ProjectAccessDeniedException.class, () -> service.totalHours(ca, project, filter));
    }
    @Test void correctionsAreVersionedAuditedAndDoNotBreakCreateRetries() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds); TimeSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var tenant = new TenantId("time-corrections"); var project = new ProjectRef(tenant, "p");
        var alice = new SubjectRef("issuer", "alice", true); var bob = new SubjectRef("issuer", "bob", true);
        var ca = new TrustedRequestContext(alice, tenant, "a"); var cb = new TrustedRequestContext(bob, tenant, "b");
        access.grant(alice, project, Set.of(ProjectAction.VIEW, ProjectAction.LOG_TIME, ProjectAction.CREATE_WORK_ITEM));
        access.grant(bob, project, Set.of(ProjectAction.VIEW, ProjectAction.LOG_TIME));
        var items = new JdbcWorkItemService(ds, access); var item = items.create(ca, new CreateWorkItemCommand(project, "任务"));
        var service = new JdbcTimeEntryService(ds, access, items); var id = UUID.randomUUID(); var date = LocalDate.of(2026,11,19);
        var initial = new TimeEntryCommand(id, item.id(), date, new BigDecimal("1.50"), "研发", "接口");
        service.record(ca, project, initial);
        var edit = new TimeEntryCorrection(date, new BigDecimal("2.00"), "研发", "接口实现", "补充遗漏");
        assertThrows(IllegalArgumentException.class, () -> new TimeEntryCorrection(date, BigDecimal.ONE, "研发", "", " "));
        var updated = service.correct(ca, project, id, 1, edit);
        assertEquals(2, updated.version()); assertEquals(new BigDecimal("2.00"), updated.hours());
        assertEquals(updated, service.record(ca, project, initial));
        assertThrows(TimeEntryConflictException.class, () -> service.correct(ca, project, id, 1, edit));
        assertThrows(IllegalArgumentException.class, () -> service.correct(cb, project, id, 2, edit));
        var history = service.history(ca, project, id);
        assertEquals(1, history.size()); assertEquals("补充遗漏", history.getFirst().reason());
        assertEquals(new BigDecimal("1.50"), history.getFirst().previousHours());
        var cancelled = service.voidEntry(ca, project, id, 2, "重复登记");
        assertTrue(cancelled.voided()); assertEquals(3, cancelled.version());
        assertThrows(TimeEntryConflictException.class, () -> service.correct(ca, project, id, 3, edit));
        assertEquals(2, service.history(ca, project, id).size());
        assertEquals(cancelled, service.record(ca, project, initial));
        access.revoke(alice, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.history(ca, project, id));
    }
    @Test void recordsIdempotentlyAndIsolatesPeopleAndProjects() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds); TimeSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var tenant = new TenantId("time-test"); var project = new ProjectRef(tenant, "p"); var otherProject = new ProjectRef(tenant, "other");
        var a = new SubjectRef("issuer", "Alice", true); var b = new SubjectRef("issuer", "alice", true);
        var ca = new TrustedRequestContext(a, tenant, "a"); var cb = new TrustedRequestContext(b, tenant, "b");
        access.grant(a, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.LOG_TIME));
        access.grant(b, project, Set.of(ProjectAction.VIEW, ProjectAction.LOG_TIME));
        access.grant(a, otherProject, Set.of(ProjectAction.VIEW, ProjectAction.LOG_TIME));
        var items = new JdbcWorkItemService(ds, access); var item = items.create(ca, new CreateWorkItemCommand(project, "开发"));
        var service = new JdbcTimeEntryService(ds, access, items);
        var id = UUID.randomUUID(); var date = LocalDate.of(2026, 11, 19);
        var command = new TimeEntryCommand(id, item.id(), date, new BigDecimal("1.50"), "研发", "实现功能");
        assertEquals(service.record(ca, project, command), service.record(ca, project, command));
        assertThrows(TimeEntryConflictException.class, () -> service.record(ca, project, new TimeEntryCommand(id, item.id(), date, BigDecimal.TWO, "研发", "实现功能")));
        assertEquals(1, service.mine(ca, project).size()); assertTrue(service.mine(cb, project).isEmpty());
        assertTrue(service.mine(ca, otherProject).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> service.record(ca, otherProject, command));
        var anotherTenant = new TenantId("other-tenant"); var foreign = new ProjectRef(anotherTenant, "p");
        assertThrows(TenantAccessDeniedException.class, () -> service.mine(ca, foreign));
        access.grant(b, project, Set.of(ProjectAction.VIEW));
        assertThrows(ProjectAccessDeniedException.class, () -> service.record(cb, project, command));
        access.grant(b, project, Set.of(ProjectAction.LOG_TIME));
        assertThrows(ProjectAccessDeniedException.class, () -> service.record(cb, project, command));
        access.revoke(a, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.mine(ca, project));
        assertThrows(ProjectAccessDeniedException.class, () -> service.record(ca, project, command));
    }
}
