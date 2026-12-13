package com.yunect.devflow.workitem.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.util.Set;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class JdbcWorkItemServiceTest {
    @Test void severitySummarySeparatesUnfinishedCompletedAndUnknownWithinProject() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("severity-metrics");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var actor=new SubjectRef("issuer","owner",true);var context=new TrustedRequestContext(actor,tenant,"r");for(var p:List.of(project,other))access.grant(actor,p,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));var service=new JdbcWorkItemService(ds,access);
        var open=service.create(context,new CreateWorkItemCommand(project,"未完成",WorkItemType.DEFECT));var done=service.create(context,new CreateWorkItemCommand(project,"已完成",WorkItemType.DEFECT));var unknown=service.create(context,new CreateWorkItemCommand(project,"异常状态",WorkItemType.DEFECT));var unset=service.create(context,new CreateWorkItemCommand(project,"未设置",WorkItemType.DEFECT));var corrupt=service.create(context,new CreateWorkItemCommand(project,"异常严重程度",WorkItemType.DEFECT));service.create(context,new CreateWorkItemCommand(project,"任务"));service.create(context,new CreateWorkItemCommand(other,"其他项目",WorkItemType.DEFECT));
        for(var item:List.of(open,done,unknown,corrupt))service.setSeverity(context,project,item.id(),0,UUID.randomUUID(),WorkItemDetailsService.Severity.MAJOR);
        var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);jdbc.update("UPDATE work_items SET status='DONE' WHERE id=?",done.id().value().toString());jdbc.update("UPDATE work_items SET status='unexpected' WHERE id=?",unknown.id().value().toString());jdbc.update("UPDATE work_item_severity SET severity='invalid' WHERE item_id=?",corrupt.id().value().toString());
        var rows=service.defectSeveritySummary(context,project);assertEquals(Set.of(new DefectSeveritySummary("MAJOR",1,1,1),new DefectSeveritySummary("UNSET",1,0,0),new DefectSeveritySummary("UNKNOWN",1,0,0)),Set.copyOf(rows));access.revoke(actor,project);assertThrows(ProjectAccessDeniedException.class,()->service.defectSeveritySummary(context,project));
    }
    @Test void personalDefectsIncludeSeverityInAllPersonalQueries() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("personal-severity");var project=new ProjectRef(tenant,"p");var actor=new SubjectRef("issuer","alice",true);var other=new SubjectRef("issuer","bob",true);var ctx=new TrustedRequestContext(actor,tenant,"r");access.grant(actor,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));access.grant(other,project,Set.of(ProjectAction.VIEW));var service=new JdbcWorkItemService(ds,access,(subject,p)->true);
        var defect=service.create(ctx,new CreateWorkItemCommand(project,"登录缺陷",WorkItemType.DEFECT));service.setSeverity(ctx,project,defect.id(),0,UUID.randomUUID(),WorkItemDetailsService.Severity.CRITICAL);service.assign(ctx,project,defect.id(),1,actor);var unset=service.create(ctx,new CreateWorkItemCommand(project,"未设置缺陷",WorkItemType.DEFECT));service.assign(ctx,project,unset.id(),1,actor);var another=service.create(ctx,new CreateWorkItemCommand(project,"他人缺陷",WorkItemType.DEFECT));service.assign(ctx,project,another.id(),1,other);
        for(var page:List.of(service.personalWorkPage(ctx,project,null,50),service.unfinishedPersonalWorkWithPlans(ctx,project,null,50),service.searchPersonalWork(ctx,project,"缺陷",null,50))){assertEquals(2,page.items().size());var selected=page.items().stream().filter(row->row.item().id().equals(defect.id())).findFirst().orElseThrow();assertTrue(selected.severityAvailable());assertEquals(WorkItemDetailsService.Severity.CRITICAL,selected.severity());var empty=page.items().stream().filter(row->row.item().id().equals(unset.id())).findFirst().orElseThrow();assertTrue(empty.severityAvailable());assertNull(empty.severity());}
        new org.springframework.jdbc.core.JdbcTemplate(ds).update("UPDATE work_item_severity SET severity='UNKNOWN' WHERE tenant_id=? AND project_id=? AND item_id=?",tenant.value(),project.localId(),defect.id().value().toString());
        for(var page:List.of(service.personalWorkPage(ctx,project,null,50),service.unfinishedPersonalWorkWithPlans(ctx,project,null,50),service.searchPersonalWork(ctx,project,"缺陷",null,50))){assertEquals(2,page.items().size());var invalid=page.items().stream().filter(row->row.item().id().equals(defect.id())).findFirst().orElseThrow();assertFalse(invalid.severityAvailable());assertNull(invalid.severity());}
        access.revoke(actor,project);assertThrows(ProjectAccessDeniedException.class,()->service.personalWorkPage(ctx,project,null,50));
    }
    @Test void initialSeverityIsAtomicAndRetriesOriginalIntentEvenAfterChanges() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("initial-severity");var project=new ProjectRef(tenant,"p");var actor=new SubjectRef("issuer","tester",true);var ctx=new TrustedRequestContext(actor,tenant,"r");access.grant(actor,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));var service=new JdbcWorkItemService(ds,access);
        var command=new CreateWorkItemCommand(project,"缺陷",WorkItemType.DEFECT);var id=new WorkItemId(UUID.randomUUID());var initial=new WorkItemDetails("","复现","预期","实际");var major=WorkItemDetailsService.Severity.MAJOR;var critical=WorkItemDetailsService.Severity.CRITICAL;
        service.createWithDetails(ctx,id,command,initial,major);assertEquals(new WorkItemDetailsService.SeverityState(major,1),service.severity(ctx,project,id));assertEquals(major,service.severityHistory(ctx,project,id).getFirst().current());assertEquals(id,service.createWithDetails(ctx,id,command,initial,major).id());assertThrows(WorkItemConflictException.class,()->service.createWithDetails(ctx,id,command,initial,critical));assertThrows(WorkItemConflictException.class,()->service.createWithDetails(ctx,id,command,initial));assertThrows(ProjectAccessDeniedException.class,()->service.setSeverity(ctx,project,id,1,UUID.randomUUID(),critical));
        access.grant(actor,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));service.setSeverity(ctx,project,id,1,UUID.randomUUID(),critical);assertEquals(id,service.createWithDetails(ctx,id,command,initial,major).id());assertEquals(critical,service.severity(ctx,project,id).severity());
        var plannedId=new WorkItemId(UUID.randomUUID());var plan=new StandaloneInitialWorkItemPlan(command,null,null,java.time.LocalDate.of(2026,12,20),WorkItemPriority.HIGH,major);service.createStandaloneWithInitialPlan(ctx,plannedId,plan);assertEquals(major,service.severity(ctx,project,plannedId).severity());assertEquals(plannedId,service.createStandaloneWithInitialPlan(ctx,plannedId,plan).id());assertThrows(WorkItemConflictException.class,()->service.createStandaloneWithInitialPlan(ctx,plannedId,new StandaloneInitialWorkItemPlan(command,null,null,java.time.LocalDate.of(2026,12,20),WorkItemPriority.HIGH,critical)));
        assertThrows(IllegalArgumentException.class,()->new StandaloneInitialWorkItemPlan(new CreateWorkItemCommand(project,"任务"),null,null,null,WorkItemPriority.NORMAL,major));
    }
    @Test void severitySearchPagesWithinAuthorizedProjectAndIncludesUnsetDefects() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("severity-search");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var actor=new SubjectRef("issuer","user",true);var ctx=new TrustedRequestContext(actor,tenant,"r");
        for(var p:List.of(project,other))access.grant(actor,p,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));
        var service=new JdbcWorkItemService(ds,access);var a=service.create(ctx,new CreateWorkItemCommand(project,"严重一",WorkItemType.DEFECT));var b=service.create(ctx,new CreateWorkItemCommand(project,"严重二",WorkItemType.DEFECT));var unset=service.create(ctx,new CreateWorkItemCommand(project,"未设置",WorkItemType.DEFECT));service.create(ctx,new CreateWorkItemCommand(project,"任务"));var outside=service.create(ctx,new CreateWorkItemCommand(other,"其他项目",WorkItemType.DEFECT));
        for(var item:List.of(a,b))service.setSeverity(ctx,project,item.id(),0,UUID.randomUUID(),WorkItemDetailsService.Severity.MAJOR);service.setSeverity(ctx,other,outside.id(),0,UUID.randomUUID(),WorkItemDetailsService.Severity.MAJOR);
        var major=new WorkItemFilter(null,null,null,null,null,null,null,null,null,false,false,null,null,"MAJOR");var first=service.searchWorkItemsWithPlans(ctx,project,major,null,1);assertEquals(1,first.items().size());assertEquals(WorkItemDetailsService.Severity.MAJOR,first.items().getFirst().severity());assertNotNull(first.nextCursor());var second=service.searchWorkItemsWithPlans(ctx,project,major,first.nextCursor(),1);assertEquals(Set.of(a.id(),b.id()),Set.of(first.items().getFirst().item().id(),second.items().getFirst().item().id()));assertNull(second.nextCursor());
        var noSeverity=new WorkItemFilter(null,null,null,null,null,null,null,null,null,false,false,null,null,"UNSET");assertEquals(List.of(unset.id()),service.searchWorkItemsWithPlans(ctx,project,noSeverity,null,50).items().stream().map(row->row.item().id()).toList());assertThrows(IllegalArgumentException.class,()->new WorkItemFilter(null,null,null,null,null,null,null,null,null,false,false,null,null,"unknown"));access.revoke(actor,project);assertThrows(ProjectAccessDeniedException.class,()->service.searchWorkItemsWithPlans(ctx,project,major,null,50));
    }
    @Test void defectSeverityHasIndependentRevisionHistoryAndAuthorization() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("severity-test");var project=new ProjectRef(tenant,"p");var actor=new SubjectRef("issuer","owner",true);var viewer=new SubjectRef("issuer","viewer",true);var ctx=new TrustedRequestContext(actor,tenant,"r");var view=new TrustedRequestContext(viewer,tenant,"r");access.grant(actor,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));access.grant(viewer,project,Set.of(ProjectAction.VIEW));var service=new JdbcWorkItemService(ds,access);
        var defect=service.create(ctx,new CreateWorkItemCommand(project,"失败",WorkItemType.DEFECT));var task=service.create(ctx,new CreateWorkItemCommand(project,"任务"));assertEquals(new WorkItemDetailsService.SeverityState(null,0),service.severity(view,project,defect.id()));assertThrows(IllegalArgumentException.class,()->service.severity(ctx,project,task.id()));
        var request=UUID.randomUUID();var next=service.setSeverity(ctx,project,defect.id(),0,request,WorkItemDetailsService.Severity.CRITICAL);assertEquals(1,next.revision());assertEquals(next,service.setSeverity(ctx,project,defect.id(),0,request,WorkItemDetailsService.Severity.CRITICAL));assertThrows(WorkItemConflictException.class,()->service.setSeverity(ctx,project,defect.id(),0,request,WorkItemDetailsService.Severity.MINOR));assertThrows(ProjectAccessDeniedException.class,()->service.setSeverity(view,project,defect.id(),1,UUID.randomUUID(),null));
        service.setSeverity(ctx,project,defect.id(),1,UUID.randomUUID(),WorkItemDetailsService.Severity.MINOR);var history=service.severityHistory(view,project,defect.id());assertEquals(2,history.size());assertEquals(WorkItemDetailsService.Severity.CRITICAL,history.getFirst().previous());assertEquals(WorkItemDetailsService.Severity.MINOR,history.getFirst().current());assertEquals(1,service.get(ctx,project,defect.id()).version());assertThrows(WorkItemConflictException.class,()->service.setSeverity(ctx,project,defect.id(),1,UUID.randomUUID(),null));access.revoke(viewer,project);assertThrows(ProjectAccessDeniedException.class,()->service.severity(view,project,defect.id()));
    }
    @Test void defectCanBeCreatedWithInitialDetailsWithoutEditPermission() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var tenant=new TenantId("initial-defect");var project=new ProjectRef(tenant,"p");var actor=new SubjectRef("issuer","tester",true);var other=new SubjectRef("issuer","other",true);var ctx=new TrustedRequestContext(actor,tenant,"test");var otherCtx=new TrustedRequestContext(other,tenant,"test");
        access.grant(actor,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));access.grant(other,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));
        var service=new JdbcWorkItemService(ds,access);var id=new WorkItemId(UUID.randomUUID());var command=new CreateWorkItemCommand(project,"登录失败",WorkItemType.DEFECT);var initial=new WorkItemDetails("","打开登录页","成功","失败");
        var created=service.createWithDetails(ctx,id,command,initial);assertEquals(1,created.version());assertEquals(initial,service.details(ctx,project,id).details());assertEquals(1,service.detailHistory(ctx,project,id).size());
        assertThrows(ProjectAccessDeniedException.class,()->service.updateDetails(ctx,project,id,1,new WorkItemDetails("","变化","","")));
        assertEquals(id,service.createWithDetails(ctx,id,command,initial).id());assertThrows(WorkItemConflictException.class,()->service.createWithDetails(ctx,id,command,new WorkItemDetails("","不同","","")));assertThrows(WorkItemConflictException.class,()->service.createWithDetails(otherCtx,id,command,initial));assertThrows(WorkItemConflictException.class,()->service.create(ctx,id,command));
        access.grant(actor,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));service.updateDetails(ctx,project,id,1,new WorkItemDetails("","后续编辑","",""));assertEquals(2,service.createWithDetails(ctx,id,command,initial).version());
        var oldId=new WorkItemId(UUID.randomUUID());service.create(ctx,oldId,command);assertThrows(WorkItemConflictException.class,()->service.createWithDetails(ctx,oldId,command,initial));
        access.revoke(actor,project);assertThrows(ProjectAccessDeniedException.class,()->service.createWithDetails(ctx,id,command,initial));
    }
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("work_item_test").withUsername("work_item_test").withPassword("test_password");

    @Test void personalProjectHintsFilterCandidatesAndRecheckAccess() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var actor=new SubjectRef("issuer","hint-user",true);var other=new SubjectRef("issuer","someone-else",true);var tenant=new TenantId("hint-test");var p=new ProjectRef(tenant,"p");var empty=new ProjectRef(tenant,"empty");var excluded=new ProjectRef(tenant,"excluded");var ctx=new TrustedRequestContext(actor,tenant,"r");
        for(var project:List.of(p,empty,excluded))access.grant(actor,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));
        var service=new JdbcWorkItemService(ds,access,(subject,scope)->true);var assigned=service.create(ctx,new CreateWorkItemCommand(p,"assigned"));service.assign(ctx,p,assigned.id(),1,actor);
        var otherItem=service.create(ctx,new CreateWorkItemCommand(empty,"other"));service.assign(ctx,empty,otherItem.id(),1,other);
        var excludedItem=service.create(ctx,new CreateWorkItemCommand(excluded,"excluded"));service.assign(ctx,excluded,excludedItem.id(),1,actor);
        assertEquals(Set.of(p),service.personalProjectHints(ctx,List.of(p,empty)).projects());assertTrue(service.personalProjectHints(ctx,List.of()).projects().isEmpty());
        assertThrows(IllegalArgumentException.class,()->service.personalProjectHints(ctx,List.of(p,p)));assertThrows(IllegalArgumentException.class,()->service.personalProjectHints(ctx,List.of(new ProjectRef(new TenantId("other-tenant"),"p"))));
        access.revoke(actor,empty);assertThrows(ProjectAccessDeniedException.class,()->service.personalProjectHints(ctx,List.of(p,empty)));
        access.grant(actor,empty,Set.of(ProjectAction.VIEW));access.revoke(actor,p);assertThrows(ProjectAccessDeniedException.class,()->service.personalProjectHints(ctx,List.of(p,empty)));
    }

    @Test void unassignedMetricCountsOnlyVisibleProjectUnfinishedItems() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var actor=new SubjectRef("issuer","metric-owner",true);var tenant=new TenantId("unassigned-metric");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var ctx=new TrustedRequestContext(actor,tenant,"r");
        access.grant(actor,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));access.grant(actor,other,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));var service=new JdbcWorkItemService(ds,access,(subject,scope)->true);
        service.create(ctx,new CreateWorkItemCommand(project,"未分派任务"));service.create(ctx,new CreateWorkItemCommand(project,"未分派缺陷",WorkItemType.DEFECT));var assigned=service.create(ctx,new CreateWorkItemCommand(project,"已分派"));service.assign(ctx,project,assigned.id(),1,actor);
        var done=service.create(ctx,new CreateWorkItemCommand(project,"已完成"));service.transition(ctx,project,done.id(),1,WorkItemStatus.IN_PROGRESS);service.transition(ctx,project,done.id(),2,WorkItemStatus.DONE);service.create(ctx,new CreateWorkItemCommand(other,"其他项目"));
        var unknown=service.create(ctx,new CreateWorkItemCommand(project,"状态异常"));
        new org.springframework.jdbc.core.JdbcTemplate(ds).update("UPDATE work_items SET status='todo' WHERE id=?",unknown.id().value().toString());
        var filter=new WorkItemFilter(null,null,null,null,null,null,null,null,null,true,true);
        var matching=service.searchWorkItems(ctx,project,filter,null,10).items();
        assertEquals(2,service.unassignedUnfinishedCount(ctx,project));
        assertEquals(service.unassignedUnfinishedCount(ctx,project),matching.size());
        assertEquals(Set.of("未分派任务","未分派缺陷"),matching.stream().map(WorkItemView::title).collect(java.util.stream.Collectors.toSet()));
        assertEquals(1,service.unassignedUnfinishedCount(ctx,other));access.revoke(actor,project);assertThrows(ProjectAccessDeniedException.class,()->service.unassignedUnfinishedCount(ctx,project));
    }

    @Test void publicNumbersCoverTasksAndDefectsAndRespectProjectScope() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var actor=new SubjectRef("issuer","number-owner",true);var tenant=new TenantId("number-test");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var ctx=new TrustedRequestContext(actor,tenant,"r");
        access.grant(actor,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));access.grant(actor,other,Set.of(ProjectAction.VIEW));var service=new JdbcWorkItemService(ds,access);
        var task=service.create(ctx,new CreateWorkItemCommand(project,"任务"));var bug=service.create(ctx,new CreateWorkItemCommand(project,"缺陷",WorkItemType.DEFECT));
        long taskNumber=service.publicNumber(ctx,project,task.id()),bugNumber=service.publicNumber(ctx,project,bug.id());assertTrue(taskNumber>0);assertNotEquals(taskNumber,bugNumber);assertEquals(java.util.Map.of(task.id().value(),taskNumber,bug.id().value(),bugNumber),service.publicNumbers(ctx,project,List.of(task.id().value(),bug.id().value(),UUID.randomUUID())));assertTrue(service.publicNumbers(ctx,other,List.of(task.id().value())).isEmpty());assertEquals(task.id(),service.findByPublicNumber(ctx,project,taskNumber));assertEquals(bug.id(),service.findByPublicNumber(ctx,project,bugNumber));var code=String.format("BUG-%05d",bugNumber);assertTrue(service.searchWorkItems(ctx,project,new WorkItemFilter(null,null,null,null,"BUG-"+bugNumber),null,10).items().stream().anyMatch(x->x.id().equals(bug.id())));assertTrue(service.searchWorkItems(ctx,project,new WorkItemFilter(null,null,null,null,"TASK-"+taskNumber),null,10).items().stream().anyMatch(x->x.id().equals(task.id())));assertEquals(bug.id(),service.searchWorkItems(ctx,project,new WorkItemFilter(null,null,null,null,code.substring(4)),null,10).items().stream().filter(x->x.id().equals(bug.id())).findFirst().orElseThrow().id());assertTrue(service.searchWorkItems(ctx,other,new WorkItemFilter(null,null,null,null,code),null,10).items().isEmpty());assertThrows(IllegalArgumentException.class,()->service.findByPublicNumber(ctx,other,taskNumber));
        assertEquals(bug.id(),service.searchWorkItems(ctx,project,new WorkItemFilter(null,null,null,null,"BUG-000000"+bugNumber),null,10).items().getFirst().id());
        var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);jdbc.update("UPDATE work_items SET public_number=123456 WHERE id=?",bug.id().value().toString());
        assertEquals(bug.id(),service.searchWorkItems(ctx,project,new WorkItemFilter(WorkItemType.DEFECT,null,null,null,"2345"),null,10).items().getFirst().id());
        assertEquals(bug.id(),service.searchWorkItems(ctx,project,new WorkItemFilter(null,null,null,null,"bug-123456"),null,10).items().getFirst().id());
        assertEquals(bug.id(),service.searchWorkItems(ctx,project,new WorkItemFilter(null,null,null,null,"bug-000123456"),null,10).items().getFirst().id());
        assertEquals(bug.id(),service.searchWorkItems(ctx,project,new WorkItemFilter(null,null,null,null,"000123"),null,10).items().getFirst().id());
        assertTrue(service.searchWorkItems(ctx,other,new WorkItemFilter(null,null,null,null,"123456"),null,10).items().isEmpty());access.revoke(actor,project);assertThrows(ProjectAccessDeniedException.class,()->service.searchWorkItems(ctx,project,new WorkItemFilter(null,null,null,null,"2345"),null,10));assertThrows(ProjectAccessDeniedException.class,()->service.publicNumber(ctx,project,task.id()));
    }

    @Test void unfinishedFilterExcludesCompletedAndUnknownStatuses() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()); WorkItemSchemaMigrator.migrate(ds);
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard()); var actor=new SubjectRef("issuer","unfinished",true); var tenant=new TenantId("unfinished"); var project=new ProjectRef(tenant,"p"); var context=new TrustedRequestContext(actor,tenant,"r");
        access.grant(actor,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM)); var service=new JdbcWorkItemService(ds,access);
        var todo=service.create(context,new CreateWorkItemCommand(project,"待处理")); var done=service.create(context,new CreateWorkItemCommand(project,"完成")); var unknown=service.create(context,new CreateWorkItemCommand(project,"未知"));
        var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds); jdbc.update("UPDATE work_items SET status='DONE' WHERE id=?",done.id().value().toString()); jdbc.update("UPDATE work_items SET status='blocked' WHERE id=?",unknown.id().value().toString());
        var filter=new WorkItemFilter(WorkItemType.TASK,null,null,null,null,null,null,null,null,true);
        assertEquals(List.of(todo.id()),service.searchWorkItems(context,project,filter,null,10).items().stream().map(WorkItemView::id).toList());
        var blocked=new WorkItemFilter(WorkItemType.TASK,WorkItemStatus.BLOCKED,null,null,null); assertTrue(service.searchWorkItems(context,project,blocked,null,10).items().isEmpty());
        access.revoke(actor,project); assertThrows(ProjectAccessDeniedException.class,()->service.searchWorkItems(context,project,filter,null,10));
    }

    @Test void plannedDateSummaryCountsOnlyUnfinishedItemsInTheAuthorizedProject() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var actor=new SubjectRef("issuer","date-summary",true);var tenant=new TenantId("date-summary");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var context=new TrustedRequestContext(actor,tenant,"r");access.grant(actor,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));access.grant(actor,other,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));var service=new JdbcWorkItemService(ds,access);var date=java.time.LocalDate.of(2026,11,22);
        var late=service.create(context,new CreateWorkItemCommand(project,"逾期任务"));service.updatePlan(context,project,late.id(),1,new WorkItemPlan("逾期任务",WorkItemPriority.NORMAL,null,date.minusDays(1)));service.create(context,new CreateWorkItemCommand(project,"未安排"));var today=service.create(context,new CreateWorkItemCommand(project,"今天到期"));service.updatePlan(context,project,today.id(),1,new WorkItemPlan("今天到期",WorkItemPriority.NORMAL,null,date));service.create(context,new CreateWorkItemCommand(other,"其他项目"));
        var completed=service.create(context,new CreateWorkItemCommand(project,"已完成"));var unknown=service.create(context,new CreateWorkItemCommand(project,"状态未知"));var defect=service.create(context,new CreateWorkItemCommand(project,"逾期缺陷",WorkItemType.DEFECT));service.updatePlan(context,project,defect.id(),1,new WorkItemPlan("逾期缺陷",WorkItemPriority.NORMAL,null,date.minusDays(1)));var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);jdbc.update("UPDATE work_items SET status='DONE' WHERE id=?",completed.id().value().toString());jdbc.update("UPDATE work_items SET status='todo' WHERE id=?",unknown.id().value().toString());jdbc.update("UPDATE work_items SET assignee_issuer=?,assignee_subject=? WHERE id=?","issuer","developer",late.id().value().toString());
        var result=service.plannedDateSummary(context,project,date);assertEquals(date,result.asOf());var tasks=result.items().stream().filter(x->x.type()==WorkItemType.TASK).findFirst().orElseThrow();assertEquals(1,tasks.overdue());assertEquals(1,tasks.unscheduled());assertEquals(1,tasks.unknownStatus());assertEquals(1,result.items().stream().filter(x->x.type()==WorkItemType.DEFECT).findFirst().orElseThrow().overdue());
        assertEquals(List.of(late.id()),service.plannedDateItems(context,project,date,WorkItemType.TASK,"overdue",null,10).items().stream().map(WorkItemView::id).toList());var planned=service.plannedDateItemsWithPlans(context,project,date,WorkItemType.TASK,"overdue",null,10);assertEquals(date.minusDays(1),planned.items().getFirst().dueDate());assertEquals(late.id(),planned.items().getFirst().item().id());assertEquals("developer",planned.items().getFirst().item().assigneeSubject());assertEquals(1,service.plannedDateItems(context,project,date,WorkItemType.TASK,"unscheduled",null,10).items().size());service.create(context,new CreateWorkItemCommand(project,"另一个未安排"));var first=service.plannedDateItems(context,project,date,WorkItemType.TASK,"unscheduled",null,1);assertEquals(1,first.items().size());assertNotNull(first.nextCursor());var second=service.plannedDateItems(context,project,date,WorkItemType.TASK,"unscheduled",first.nextCursor(),1);assertEquals(1,second.items().size());assertNull(second.nextCursor());assertNotEquals(first.items().getFirst().id(),second.items().getFirst().id());assertThrows(IllegalArgumentException.class,()->service.plannedDateItems(context,project,date,WorkItemType.TASK,"invalid",null,10));access.revoke(actor,project);assertThrows(ProjectAccessDeniedException.class,()->service.plannedDateSummary(context,project,date));assertThrows(ProjectAccessDeniedException.class,()->service.plannedDateItemsWithPlans(context,project,date,WorkItemType.TASK,"overdue",null,10));
    }

    @Test void batchTitlesRespectProjectScopeAndCurrentPermission() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var actor=new SubjectRef("issuer","title-reader",true);var tenant=new TenantId("title-batch");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var context=new TrustedRequestContext(actor,tenant,"r");
        access.grant(actor,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));access.grant(actor,other,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));var service=new JdbcWorkItemService(ds,access);var first=service.create(context,new CreateWorkItemCommand(project,"项目内任务"));var outside=service.create(context,new CreateWorkItemCommand(other,"其他项目任务"));
        var names=service.titles(context,project,List.of(first.id().value(),outside.id().value()));assertEquals(java.util.Map.of(first.id().value(),"项目内任务"),names);assertTrue(service.titles(context,project,List.of()).isEmpty());assertThrows(IllegalArgumentException.class,()->service.titles(context,project,java.util.Collections.nCopies(101,UUID.randomUUID())));access.revoke(actor,project);assertThrows(ProjectAccessDeniedException.class,()->service.titles(context,project,List.of(first.id().value())));
    }
    @Test void standaloneInitialPlanningIsAtomicAndReplayPreservesChanges() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()); WorkItemSchemaMigrator.migrate(ds);
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard()); var actor=new SubjectRef("issuer","standalone-planner",true);var assignee=new SubjectRef("issuer","developer",true);
        var tenant=new TenantId("standalone-plan");var project=new ProjectRef(tenant,"p");var context=new TrustedRequestContext(actor,tenant,"r");
        access.grant(actor,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));
        var service=new JdbcWorkItemService(ds,access,(subject,scope)->subject.equals(assignee));var id=new WorkItemId(UUID.randomUUID());
        var initial=new StandaloneInitialWorkItemPlan(new CreateWorkItemCommand(project,"接口开发",WorkItemType.TASK),assignee,java.time.LocalDate.of(2026,12,1),java.time.LocalDate.of(2026,12,4));
        var item=service.createStandaloneWithInitialPlan(context,id,initial);assertEquals("developer",item.assigneeSubject());assertEquals(initial.dueDate(),service.plan(context,project,id).plan().dueDate());
        assertEquals("developer",service.assignmentHistory(context,project,id).getFirst().newSubject());assertEquals(initial.dueDate(),service.planHistory(context,project,id).getFirst().current().dueDate());
        var updated=service.updatePlan(context,project,id,1,new WorkItemPlan("接口开发",WorkItemPriority.HIGH,null,java.time.LocalDate.of(2026,12,10)));
        assertEquals(updated.version(),service.createStandaloneWithInitialPlan(context,id,initial).version());assertEquals(java.time.LocalDate.of(2026,12,10),service.plan(context,project,id).plan().dueDate());
        assertThrows(WorkItemConflictException.class,()->service.createStandaloneWithInitialPlan(context,id,new StandaloneInitialWorkItemPlan(initial.command(),assignee,null,null)));
        assertThrows(WorkItemConflictException.class,()->service.create(context,id,initial.command()));
        var legacyId=new WorkItemId(UUID.randomUUID());var legacySource=new InitialWorkItemPlan(initial.command(),assignee,initial.startDate(),initial.dueDate(),UUID.randomUUID(),1);service.createWithInitialPlan(context,legacyId,legacySource);
        new org.springframework.jdbc.core.JdbcTemplate(ds).update("UPDATE work_item_initial_plans SET source_requirement=NULL,source_version=NULL WHERE item_id=?",legacyId.value().toString());
        assertThrows(WorkItemConflictException.class,()->service.createStandaloneWithInitialPlan(context,legacyId,initial));
        assertThrows(IllegalArgumentException.class,()->new StandaloneInitialWorkItemPlan(initial.command(),assignee,java.time.LocalDate.of(2026,12,5),java.time.LocalDate.of(2026,12,4)));
        var rejected=new WorkItemId(UUID.randomUUID());assertThrows(WorkItemAssigneeUnavailableException.class,()->service.createStandaloneWithInitialPlan(context,rejected,new StandaloneInitialWorkItemPlan(initial.command(),new SubjectRef("issuer","unknown",true),null,null)));
        assertThrows(IllegalArgumentException.class,()->service.get(context,project,rejected));access.revoke(actor,project);assertThrows(ProjectAccessDeniedException.class,()->service.createStandaloneWithInitialPlan(context,id,initial));
    }

    @Test void standaloneCreationPersistsInitialPriorityAndRejectsConflictingReplay() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()); WorkItemSchemaMigrator.migrate(ds);
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard()); var actor=new SubjectRef("issuer","priority-owner",true);
        var tenant=new TenantId("priority-plan");var project=new ProjectRef(tenant,"p");var context=new TrustedRequestContext(actor,tenant,"r");
        access.grant(actor,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));
        var service=new JdbcWorkItemService(ds,access);var id=new WorkItemId(UUID.randomUUID());
        var command=new CreateWorkItemCommand(project,"优先处理接口",WorkItemType.TASK);
        var initial=new StandaloneInitialWorkItemPlan(command,null,null,null,WorkItemPriority.URGENT);
        service.createStandaloneWithInitialPlan(context,id,initial);assertEquals(WorkItemPriority.URGENT,service.plan(context,project,id).plan().priority());
        assertEquals(WorkItemPriority.URGENT,service.planHistory(context,project,id).getFirst().current().priority());
        service.updatePlan(context,project,id,1,new WorkItemPlan(command.title(),WorkItemPriority.LOW,null,null));
        service.createStandaloneWithInitialPlan(context,id,initial);assertEquals(WorkItemPriority.LOW,service.plan(context,project,id).plan().priority());
        assertThrows(WorkItemConflictException.class,()->service.createStandaloneWithInitialPlan(context,id,new StandaloneInitialWorkItemPlan(command,null,null,null,WorkItemPriority.HIGH)));
        access.revoke(actor,project);assertThrows(ProjectAccessDeniedException.class,()->service.createStandaloneWithInitialPlan(context,id,initial));
    }

    @Test void sourceBoundCreationPersistsPriorityAndRejectsConflictingReplay() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()); WorkItemSchemaMigrator.migrate(ds);
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard()); var actor=new SubjectRef("issuer","source-priority-owner",true);
        var tenant=new TenantId("source-priority");var project=new ProjectRef(tenant,"p");var context=new TrustedRequestContext(actor,tenant,"r");
        access.grant(actor,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));
        var service=new JdbcWorkItemService(ds,access);var id=new WorkItemId(UUID.randomUUID());var requirement=UUID.randomUUID();
        var command=new CreateWorkItemCommand(project,"重要任务",WorkItemType.TASK);
        var initial=new InitialWorkItemPlan(command,null,null,null,requirement,1,WorkItemPriority.HIGH);
        service.createWithInitialPlan(context,id,initial);assertEquals(WorkItemPriority.HIGH,service.plan(context,project,id).plan().priority());
        service.updatePlan(context,project,id,1,new WorkItemPlan(command.title(),WorkItemPriority.LOW,null,null));
        service.createWithInitialPlan(context,id,initial);assertEquals(WorkItemPriority.LOW,service.plan(context,project,id).plan().priority());
        assertThrows(WorkItemConflictException.class,()->service.createWithInitialPlan(context,id,new InitialWorkItemPlan(command,null,null,null,requirement,1,WorkItemPriority.URGENT)));
    }

    @Test void unfinishedPersonalPageFiltersBeforePaginationAndRechecksAccess() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()); WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard()); var user = new SubjectRef("issuer", "todo-reader", true); var tenant = new TenantId("unfinished-page");
        var project = new ProjectRef(tenant, "p"); var context = new TrustedRequestContext(user, tenant, "r");
        access.grant(user, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        var service = new JdbcWorkItemService(ds, access, (subject, scope) -> true);
        var pending=service.create(context,new CreateWorkItemCommand(project,"待办"));service.assign(context,project,pending.id(),1,user);service.updatePlan(context,project,pending.id(),2,new WorkItemPlan("待办",WorkItemPriority.HIGH,null,java.time.LocalDate.of(2026,12,4)));
        var completed=service.create(context,new CreateWorkItemCommand(project,"已完成"));service.assign(context,project,completed.id(),1,user);service.transition(context,project,completed.id(),2,WorkItemStatus.IN_PROGRESS);service.transition(context,project,completed.id(),3,WorkItemStatus.DONE);
        var page=service.unfinishedPersonalWork(context,project,null,1);assertEquals(1,page.items().size());assertEquals(pending.id(),page.items().getFirst().id());assertNull(page.nextCursor());
        var planned=service.unfinishedPersonalWorkWithPlans(context,project,null,1);assertEquals(pending.id(),planned.items().getFirst().item().id());assertEquals(WorkItemPriority.HIGH,planned.items().getFirst().priority());assertEquals(java.time.LocalDate.of(2026,12,4),planned.items().getFirst().dueDate());
        var otherIdentity=new SubjectRef("other-issuer","todo-reader",true);access.grant(otherIdentity,project,Set.of(ProjectAction.VIEW));
        assertTrue(service.unfinishedPersonalWork(new TrustedRequestContext(otherIdentity,tenant,"other"),project,null,10).items().isEmpty());
        var otherProject=new ProjectRef(tenant,"other");access.grant(user,otherProject,Set.of(ProjectAction.VIEW));assertTrue(service.unfinishedPersonalWork(context,otherProject,null,10).items().isEmpty());
        var next=service.create(context,new CreateWorkItemCommand(project,"另一待办"));service.assign(context,project,next.id(),1,user);
        var first=service.unfinishedPersonalWork(context,project,null,1);assertNotNull(first.nextCursor());
        var firstItem=first.items().getFirst();service.transition(context,project,firstItem.id(),firstItem.version(),WorkItemStatus.IN_PROGRESS);service.transition(context,project,firstItem.id(),firstItem.version()+1,WorkItemStatus.DONE);
        var second=service.unfinishedPersonalWork(context,project,first.nextCursor(),1);assertEquals(1,second.items().size());assertNotEquals(firstItem.id(),second.items().getFirst().id());
        access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->service.unfinishedPersonalWork(context,project,null,1));
    }

    @Test void recentStatusChangesAreProjectScopedAndRecheckAccess() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()); WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard()); var user = new SubjectRef("issuer", "activity", true); var tenant = new TenantId("activity");
        var project = new ProjectRef(tenant, "p"); var other = new ProjectRef(tenant, "other"); var context = new TrustedRequestContext(user, tenant, "r");
        access.grant(user, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        access.grant(user, other, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        var service = new JdbcWorkItemService(ds, access);
        var task = service.create(context, new CreateWorkItemCommand(project, "当前项目任务", WorkItemType.TASK));
        service.transition(context, project, task.id(), 1, WorkItemStatus.IN_PROGRESS);
        var outsider = service.create(context, new CreateWorkItemCommand(other, "其他项目任务", WorkItemType.TASK));
        service.transition(context, other, outsider.id(), 1, WorkItemStatus.IN_PROGRESS);
        var result = service.recentStatusChanges(context, project, 10);
        assertEquals(1, result.size()); assertEquals(task.id(), result.getFirst().itemId()); assertEquals("当前项目任务", result.getFirst().title());
        assertEquals(WorkItemStatus.TODO, result.getFirst().from()); assertEquals(WorkItemStatus.IN_PROGRESS, result.getFirst().to());
        assertEquals(user.issuer(), result.getFirst().actorIssuer()); assertEquals(user.subject(), result.getFirst().actorSubject());
        assertThrows(IllegalArgumentException.class, () -> service.recentStatusChanges(context, project, 101));
        access.revoke(user, project); assertThrows(ProjectAccessDeniedException.class, () -> service.recentStatusChanges(context, project, 10));
    }

    @Test void initialPlanningReplayCannotOverwriteLaterChanges() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()); WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard()); var actor = new SubjectRef("issuer", "planner", true); var assignee = new SubjectRef("issuer", "developer", true);
        var tenant = new TenantId("initial-plan"); var project = new ProjectRef(tenant, "p"); var context = new TrustedRequestContext(actor, tenant, "r");
        access.grant(actor, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        var service = new JdbcWorkItemService(ds, access, (subject, scope) -> true); var id = new WorkItemId(UUID.randomUUID());
        var source = UUID.randomUUID(); var initial = new InitialWorkItemPlan(new CreateWorkItemCommand(project, "接口开发"), assignee, java.time.LocalDate.of(2026, 12, 1), java.time.LocalDate.of(2026, 12, 4), source, 1);
        var created = service.createWithInitialPlan(context, id, initial);
        assertEquals("developer", created.assigneeSubject()); assertEquals(java.time.LocalDate.of(2026, 12, 4), service.plan(context, project, id).plan().dueDate());
        assertThrows(WorkItemConflictException.class, () -> service.create(context, id, new CreateWorkItemCommand(project, "接口开发")));
        var updated = service.updatePlan(context, project, id, created.version(), new WorkItemPlan("接口开发", WorkItemPriority.HIGH, null, java.time.LocalDate.of(2026, 12, 10)));
        var replay = service.createWithInitialPlan(context, id, initial);
        assertEquals(updated.version(), replay.version()); assertEquals(java.time.LocalDate.of(2026, 12, 10), service.plan(context, project, id).plan().dueDate());
        assertEquals("developer", service.assignmentHistory(context, project, id).getFirst().newSubject());
        assertEquals(java.time.LocalDate.of(2026, 12, 4), service.planHistory(context, project, id).getFirst().current().dueDate());
        assertThrows(WorkItemConflictException.class, () -> service.createWithInitialPlan(context, id, new InitialWorkItemPlan(new CreateWorkItemCommand(project, "接口开发"), assignee, null, null, source, 1)));
        assertThrows(WorkItemConflictException.class, () -> service.createWithInitialPlan(context, id, new InitialWorkItemPlan(new CreateWorkItemCommand(project, "接口开发"), assignee, initial.startDate(), initial.dueDate(), UUID.randomUUID(), 1)));
        assertThrows(WorkItemConflictException.class, () -> service.createWithInitialPlan(context, id, new InitialWorkItemPlan(new CreateWorkItemCommand(project, "接口开发"), assignee, initial.startDate(), initial.dueDate(), source, 2)));
        var other = new SubjectRef("issuer", "other-planner", true); access.grant(other, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        assertThrows(WorkItemConflictException.class, () -> service.createWithInitialPlan(new TrustedRequestContext(other, tenant, "other"), id, initial));
        access.revoke(actor, project); assertThrows(ProjectAccessDeniedException.class, () -> service.createWithInitialPlan(context, id, initial));
    }

    @Test void unplannedSourceBindingRejectsDifferentRequirementsAndLegacyIds() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var actor=new SubjectRef("issuer","unplanned",true);var tenant=new TenantId("source-bound");var project=new ProjectRef(tenant,"p");var context=new TrustedRequestContext(actor,tenant,"r");
        access.grant(actor,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));var service=new JdbcWorkItemService(ds,access,(subject,scope)->true);var id=new WorkItemId(UUID.randomUUID());var source=UUID.randomUUID();var command=new CreateWorkItemCommand(project,"接口任务");
        var original=new InitialWorkItemPlan(command,null,null,null,source,1);assertEquals(id,service.createWithInitialPlan(context,id,original).id());assertEquals(id,service.createWithInitialPlan(context,id,original).id());
        assertThrows(WorkItemConflictException.class,()->service.createWithInitialPlan(context,id,new InitialWorkItemPlan(command,null,null,null,UUID.randomUUID(),1)));
        assertThrows(WorkItemConflictException.class,()->service.createWithInitialPlan(context,id,new InitialWorkItemPlan(command,null,null,null,source,2)));
        var legacy=new WorkItemId(UUID.randomUUID());service.create(context,legacy,command);assertThrows(WorkItemConflictException.class,()->service.createWithInitialPlan(context,legacy,original));
    }

    @Test void revokedAssigneeDoesNotImplyThatAnEarlierAttemptDidNotCreateTheTask() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()); WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard()); var actor = new SubjectRef("issuer", "retry-owner", true); var assignee = new SubjectRef("issuer", "developer", true);
        var tenant = new TenantId("retry-assignee"); var project = new ProjectRef(tenant, "p"); var context = new TrustedRequestContext(actor, tenant, "r");
        access.grant(actor, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        var eligible = new java.util.concurrent.atomic.AtomicBoolean(true); var service = new JdbcWorkItemService(ds, access, (subject, scope) -> eligible.get()); var id = new WorkItemId(UUID.randomUUID());
        var initial = new InitialWorkItemPlan(new CreateWorkItemCommand(project, "开发"), assignee, null, null, UUID.randomUUID(), 1);
        service.createWithInitialPlan(context, id, initial); eligible.set(false);
        assertThrows(IllegalStateException.class, () -> service.createWithInitialPlan(context, id, initial));
        assertEquals(id, service.get(context, project, id).id());
    }

    @Test void initialPlanningRejectsUnavailableAssigneeAndConflictingConcurrentPayloads() throws Exception {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()); WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard()); var actor = new SubjectRef("issuer", "planner-2", true); var assignee = new SubjectRef("issuer", "unavailable", true);
        var tenant = new TenantId("initial-concurrent"); var project = new ProjectRef(tenant, "p"); var context = new TrustedRequestContext(actor, tenant, "r");
        access.grant(actor, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        var service = new JdbcWorkItemService(ds, access, (subject, scope) -> !subject.subject().equals("unavailable")); var badId = new WorkItemId(UUID.randomUUID());
        assertThrows(IllegalStateException.class, () -> service.createWithInitialPlan(context, badId, new InitialWorkItemPlan(new CreateWorkItemCommand(project, "不应创建"), assignee, null, null, UUID.randomUUID(), 1)));
        assertTrue(service.list(context, project).isEmpty());
        var id = new WorkItemId(UUID.randomUUID()); var first = new InitialWorkItemPlan(new CreateWorkItemCommand(project, "并发任务"), null, null, java.time.LocalDate.of(2026, 12, 1), UUID.fromString("00000000-0000-0000-0000-000000000001"), 1);
        var different = new InitialWorkItemPlan(new CreateWorkItemCommand(project, "并发任务"), null, null, java.time.LocalDate.of(2026, 12, 2), UUID.fromString("00000000-0000-0000-0000-000000000001"), 1);
        var gate = new java.util.concurrent.CountDownLatch(1); var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var one = executor.submit(() -> { gate.await(); try { service.createWithInitialPlan(context, id, first); return true; } catch (WorkItemConflictException conflict) { return false; } });
            var two = executor.submit(() -> { gate.await(); try { service.createWithInitialPlan(context, id, different); return true; } catch (WorkItemConflictException conflict) { return false; } });
            gate.countDown(); assertNotEquals(one.get(), two.get()); assertEquals(1, service.list(context, project).size());
            var actual = service.plan(context, project, id).plan().dueDate(); assertTrue(actual.equals(first.dueDate()) || actual.equals(different.dueDate()));
        } finally { executor.shutdownNow(); }
    }

    @Test void statusSummaryUsesProjectScopeAndRechecksPermission() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()); WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard()); var user = new SubjectRef("issuer", "summary", true); var tenant = new TenantId("summary");
        var project = new ProjectRef(tenant, "p"); var other = new ProjectRef(tenant, "other"); var context = new TrustedRequestContext(user, tenant, "r");
        access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM)); access.grant(user,other,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));
        var service = new JdbcWorkItemService(ds,access); var task=service.create(context,new CreateWorkItemCommand(project,"任务",WorkItemType.TASK));
        var defect=service.create(context,new CreateWorkItemCommand(project,"缺陷",WorkItemType.DEFECT)); service.transition(context,project,defect.id(),1,WorkItemStatus.BLOCKED,"等待修复");
        service.create(context,new CreateWorkItemCommand(other,"不属于本项目",WorkItemType.TASK));
        var result=service.statusSummary(context,project); assertEquals(2,result.stream().mapToLong(WorkItemStatusCount::count).sum());
        assertTrue(result.contains(new WorkItemStatusCount(WorkItemType.TASK,WorkItemStatus.TODO,1))); assertTrue(result.contains(new WorkItemStatusCount(WorkItemType.DEFECT,WorkItemStatus.BLOCKED,1)));
        access.revoke(user,project); assertThrows(ProjectAccessDeniedException.class,()->service.statusSummary(context,project));
    }

    @Test void statusSummaryV2KeepsKnownCountsAndAggregatesUnknownStatuses() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var actor=new SubjectRef("issuer","v2-reader",true);var tenant=new TenantId("status-v2");var project=new ProjectRef(tenant,"p");var context=new TrustedRequestContext(actor,tenant,"r");
        access.grant(actor,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));var service=new JdbcWorkItemService(ds,access);
        service.create(context,new CreateWorkItemCommand(project,"正常任务"));var invalid1=service.create(context,new CreateWorkItemCommand(project,"异常一"));var invalid2=service.create(context,new CreateWorkItemCommand(project,"异常二"));var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);jdbc.update("UPDATE work_items SET status='todo' WHERE id=?",invalid1.id().value().toString());jdbc.update("UPDATE work_items SET status='FUTURE' WHERE id=?",invalid2.id().value().toString());
        var summary=service.statusSummaryV2(context,project);assertTrue(summary.contains(new WorkItemStatusSummaryEntry(WorkItemType.TASK,"TODO",1)));assertTrue(summary.contains(new WorkItemStatusSummaryEntry(WorkItemType.TASK,"UNKNOWN",2)));
        var first=service.unknownStatusItems(context,project,WorkItemType.TASK,null,1);assertEquals(1,first.items().size());assertNotNull(first.nextCursor());var second=service.unknownStatusItems(context,project,WorkItemType.TASK,first.nextCursor(),1);assertEquals(1,second.items().size());assertNull(second.nextCursor());assertNotEquals(first.items().getFirst().id(),second.items().getFirst().id());assertEquals(Set.of("todo","FUTURE"),Set.of(first.items().getFirst().rawStatus(),second.items().getFirst().rawStatus()));
        access.revoke(actor,project);assertThrows(ProjectAccessDeniedException.class,()->service.statusSummaryV2(context,project));assertThrows(ProjectAccessDeniedException.class,()->service.unknownStatusItems(context,project,WorkItemType.TASK,null,10));
    }

    @Test void repairsUnknownStatusWithPermissionVersionAuditAndIdempotency() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
        var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var user=new SubjectRef("issuer","repairer",true);var tenant=new TenantId("status-repair");var project=new ProjectRef(tenant,"p");var context=new TrustedRequestContext(user,tenant,"r");
        access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));var service=new JdbcWorkItemService(ds,access);var item=service.create(context,new CreateWorkItemCommand(project,"异常任务"));new org.springframework.jdbc.core.JdbcTemplate(ds).update("UPDATE work_items SET status='todo' WHERE id=?",item.id().value().toString());var request=UUID.randomUUID();
        assertThrows(ProjectAccessDeniedException.class,()->service.repairUnknownStatus(context,project,item.id(),1,"todo",WorkItemStatus.TODO,"根据记录核实",request));
        access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM,ProjectAction.MANAGE_PROJECT));
        assertThrows(RuntimeException.class,()->service.repairUnknownStatus(context,project,item.id(),2,"todo",WorkItemStatus.TODO,"根据记录核实",request));
        var result=service.repairUnknownStatus(context,project,item.id(),1,"todo",WorkItemStatus.TODO,"根据记录核实",request);assertEquals(2,result.resultVersion());assertEquals("todo",result.oldStatus());assertEquals(WorkItemStatus.TODO,result.newStatus());assertEquals(result,service.repairUnknownStatus(context,project,item.id(),1,"todo",WorkItemStatus.TODO,"根据记录核实",request));assertThrows(RuntimeException.class,()->service.repairUnknownStatus(context,project,item.id(),1,"todo",WorkItemStatus.DONE,"根据记录核实",request));assertEquals(1,service.unknownStatusRepairHistory(context,project,item.id(),null,50).items().size());assertEquals(WorkItemStatus.TODO,service.get(context,project,item.id()).status());
        assertThrows(RuntimeException.class,()->service.repairUnknownStatus(context,project,item.id(),2,"TODO",WorkItemStatus.DONE,"不应修改正常状态",UUID.randomUUID()));new org.springframework.jdbc.core.JdbcTemplate(ds).update("UPDATE work_items SET status='stale' WHERE id=?",item.id().value().toString());service.repairUnknownStatus(context,project,item.id(),2,"stale",WorkItemStatus.DONE,"再次核对",UUID.randomUUID());var first=service.unknownStatusRepairHistory(context,project,item.id(),null,1);assertEquals(3,first.items().getFirst().resultVersion());assertEquals(3,first.nextBefore());var second=service.unknownStatusRepairHistory(context,project,item.id(),first.nextBefore(),1);assertEquals(2,second.items().getFirst().resultVersion());assertNull(second.nextBefore());assertEquals(result,service.repairUnknownStatus(context,project,item.id(),1,"todo",WorkItemStatus.TODO,"根据记录核实",request));access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->service.unknownStatusRepairHistory(context,project,item.id(),null,50));
    }

    @Test void concurrentUnknownStatusRepairsHaveExactlyOneWinner() throws Exception {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);var tenant=new TenantId("status-repair-race");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("issuer","repairer",true);var context=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM,ProjectAction.MANAGE_PROJECT));var service=new JdbcWorkItemService(ds,access);var item=service.create(context,new CreateWorkItemCommand(project,"并发修复"));new org.springframework.jdbc.core.JdbcTemplate(ds).update("UPDATE work_items SET status='broken' WHERE id=?",item.id().value().toString());var gate=new java.util.concurrent.CountDownLatch(1);
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)) {var jobs=List.of(WorkItemStatus.TODO,WorkItemStatus.IN_PROGRESS).stream().map(target->pool.submit(()->{gate.await();try{service.repairUnknownStatus(context,project,item.id(),1,"broken",target,"人工核对",UUID.randomUUID());return true;}catch(WorkItemOperationConflictException expected){return false;}})).toList();gate.countDown();assertEquals(1,jobs.stream().filter(job->{try{return job.get();}catch(Exception e){throw new RuntimeException(e);}}).count());}
        assertEquals(1,service.unknownStatusRepairHistory(context,project,item.id(),null,50).items().size());assertEquals(2,service.get(context,project,item.id()).version());
    }

    @Test void personalWorkPageReturnsActualPlansAndRechecksAccess() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var actor = new SubjectRef("issuer", "personal-plan", true); var tenant = new TenantId("personal-plan");
        var project = new ProjectRef(tenant, "p"); var context = new TrustedRequestContext(actor, tenant, "request");
        access.grant(actor, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        var service = new JdbcWorkItemService(ds, access, (subject, scope) -> true);
        var planned = service.create(context, new CreateWorkItemCommand(project, "重要任务"));
        service.assign(context, project, planned.id(), 1, actor);
        service.updatePlan(context, project, planned.id(), 2, new WorkItemPlan("重要任务", WorkItemPriority.HIGH, null, java.time.LocalDate.of(2026, 12, 1)));
        var unplanned = service.create(context, new CreateWorkItemCommand(project, "普通任务"));
        service.assign(context, project, unplanned.id(), 1, actor);
        var page = service.personalWorkPage(context, project, null, 10);
        var first = page.items().stream().filter(row -> row.item().id().equals(planned.id())).findFirst().orElseThrow();
        var second = page.items().stream().filter(row -> row.item().id().equals(unplanned.id())).findFirst().orElseThrow();
        assertEquals(WorkItemPriority.HIGH, first.priority()); assertEquals(java.time.LocalDate.of(2026, 12, 1), first.dueDate());
        assertEquals(WorkItemPriority.NORMAL, second.priority()); assertNull(second.dueDate());
        assertNull(first.blockReason());
        service.transition(context,project,planned.id(),3,WorkItemStatus.BLOCKED,"等待客户确认");
        assertEquals("等待客户确认",service.personalWorkPage(context,project,null,10).items().stream().filter(row->row.item().id().equals(planned.id())).findFirst().orElseThrow().blockReason());
        service.transition(context,project,planned.id(),4,WorkItemStatus.IN_PROGRESS);
        assertNull(service.personalWorkPage(context,project,null,10).items().stream().filter(row->row.item().id().equals(planned.id())).findFirst().orElseThrow().blockReason());
        service.transition(context,project,planned.id(),5,WorkItemStatus.BLOCKED,"环境尚未就绪");
        assertEquals("环境尚未就绪",service.personalWorkPage(context,project,null,10).items().stream().filter(row->row.item().id().equals(planned.id())).findFirst().orElseThrow().blockReason());
        var one = service.personalWorkPage(context, project, null, 1);
        var two = service.personalWorkPage(context, project, one.nextCursor(), 1);
        assertEquals(1, one.items().size()); assertEquals(1, two.items().size());
        assertNotEquals(one.items().getFirst().item().id(), two.items().getFirst().item().id()); assertNull(two.nextCursor());
        assertThrows(IllegalArgumentException.class, () -> service.personalWorkPage(context, project, UUID.randomUUID(), 1));
        var otherActor = new SubjectRef("issuer", "other-user", true);
        access.grant(otherActor, project, Set.of(ProjectAction.VIEW));
        assertTrue(service.personalWorkPage(new TrustedRequestContext(otherActor, tenant, "other"), project, null, 10).items().isEmpty());
        access.revoke(actor, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.personalWorkPage(context, project, null, 10));
    }

    @Test void requirementLinkReadsFailClosedWhenAccessIsRevokedDuringQuery() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var user = new SubjectRef("issuer", "link-reader", true);
        var tenant = new TenantId("link-revocation");
        var project = new ProjectRef(tenant, "project");
        var actor = new TrustedRequestContext(user, tenant, "test");
        access.grant(user, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        var author = new JdbcWorkItemService(ds, access, (subject, scope) -> true, (a,p,id,version) -> {});
        var requirement = UUID.randomUUID();
        var item = author.create(actor, new CreateWorkItemCommand(project, "Private task"));
        author.linkRequirement(actor, project, item.id(), item.version(), requirement, 1);
        var checks = new java.util.concurrent.atomic.AtomicInteger();
        var reader = new JdbcWorkItemService(ds, (context, scope, action) -> {
            if (checks.incrementAndGet() > 1) throw new ProjectAccessDeniedException("revoked");
            access.requireAccess(context, scope, action);
        });
        for (var read : java.util.List.<Runnable>of(
                () -> reader.requirementLink(actor, project, item.id()),
                () -> reader.requirementLinkHistory(actor, project, item.id()),
                () -> reader.linkedWorkItems(actor, project, requirement, null, 10))) {
            checks.set(0);
            assertThrows(ProjectAccessDeniedException.class, read::run);
        }
    }

    @Test void pagesLinkedWorkItemsWithinProjectAndRechecksAccess() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var actor = new SubjectRef("issuer", "linked-items", true); var tenant = new TenantId("linked-items");
        var project = new ProjectRef(tenant, "p"); var other = new ProjectRef(tenant, "other");
        var context = new TrustedRequestContext(actor, tenant, "r");
        access.grant(actor, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        access.grant(actor, other, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        var service = new JdbcWorkItemService(ds, access, (subject, scope) -> true, (a, p, id, version) -> {});
        var requirement = UUID.randomUUID();
        for (int i = 1; i <= 3; i++) {
            var id = new WorkItemId(new UUID(2, i));
            service.create(context, id, new CreateWorkItemCommand(project, "任务" + i));
            service.linkRequirement(context, project, id, 1, requirement, i);
        }
        var foreign = service.create(context, new CreateWorkItemCommand(other, "其他项目"));
        service.linkRequirement(context, other, foreign.id(), 1, requirement, 1);
        var summary=service.linkedWorkSummary(context,project,requirement,2);
        assertEquals(3,summary.total());assertEquals(3,summary.todo());assertEquals(1,summary.older());assertEquals(1,summary.current());assertEquals(1,summary.newer());
        assertEquals(1,service.linkedWorkSummary(context,other,requirement,2).total());
        service.transition(context,project,new WorkItemId(new UUID(2,1)),2,WorkItemStatus.BLOCKED,"等待接口");
        new org.springframework.jdbc.core.JdbcTemplate(ds).update("INSERT INTO work_item_plans (tenant_id,project_id,item_id,priority,due_date) VALUES (?,?,?,?,?)",tenant.value(),project.localId(),new UUID(2,1).toString(),"HIGH",java.time.LocalDate.of(2026,12,25));
        var blockedSummary=service.linkedWorkSummary(context,project,requirement,2);assertEquals(1,blockedSummary.blocked());assertEquals(2,blockedSummary.todo());
        var blockedPage=service.linkedWorkItems(context,project,requirement,null,1,WorkItemStatus.BLOCKED);assertEquals(1,blockedPage.items().size());assertEquals(new UUID(2,1),blockedPage.items().getFirst().item().id().value());assertEquals("等待接口",blockedPage.items().getFirst().blockReason());assertEquals("HIGH",blockedPage.items().getFirst().priority());assertEquals(java.time.LocalDate.of(2026,12,25),blockedPage.items().getFirst().dueDate());assertNull(blockedPage.nextCursor());
        var todoPage=service.linkedWorkItems(context,project,requirement,null,1,WorkItemStatus.TODO);assertNotNull(todoPage.nextCursor());assertEquals(1,service.linkedWorkItems(context,project,requirement,todoPage.nextCursor(),1,WorkItemStatus.TODO).items().size());
        var first = service.linkedWorkItems(context, project, requirement, null, 2);
        assertEquals(2, first.items().size());
        assertEquals(1, first.items().getFirst().requirementVersion());
        var last = service.linkedWorkItems(context, project, requirement, first.nextCursor(), 2);
        assertEquals(1, last.items().size()); assertEquals(3, last.items().getFirst().requirementVersion());
        assertNull(last.nextCursor());
        service.unlinkRequirement(context, project, new WorkItemId(new UUID(2, 1)), 3);
        assertEquals(2, service.linkedWorkItems(context, project, requirement, null, 10).items().size());
        assertThrows(IllegalArgumentException.class, () -> service.linkedWorkItems(context, project, requirement, null, 101));
        access.revoke(actor, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.linkedWorkSummary(context,project,requirement,2));
        assertThrows(ProjectAccessDeniedException.class, () -> service.linkedWorkItems(context, project, requirement, first.nextCursor(), 2));
    }

    @Test void retriesStatusRequestsWithoutDuplicatingHistoryOrCrossingIdentity() throws Exception {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var actor=new SubjectRef("issuer","retry",true);var other=new SubjectRef("issuer","other",true);var tenant=new TenantId("status-retry");var project=new ProjectRef(tenant,"p");var context=new TrustedRequestContext(actor,tenant,"r");var otherContext=new TrustedRequestContext(other,tenant,"r");access.grant(actor,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));access.grant(other,project,Set.of(ProjectAction.VIEW,ProjectAction.UPDATE_WORK_ITEM));var service=new JdbcWorkItemService(ds,access);var item=service.create(context,new CreateWorkItemCommand(project,"等待接口"));var request=UUID.randomUUID();
        var gate=new java.util.concurrent.CountDownLatch(1);var pool=java.util.concurrent.Executors.newFixedThreadPool(2);try{var first=pool.submit(()->{gate.await();return service.transition(context,project,item.id(),1,WorkItemStatus.BLOCKED,"等待接口",request);});var second=pool.submit(()->{gate.await();return service.transition(context,project,item.id(),1,WorkItemStatus.BLOCKED,"等待接口",request);});gate.countDown();assertEquals(first.get(),second.get());}finally{pool.shutdownNow();}
        assertEquals(1,service.history(context,project,item.id()).size());assertThrows(WorkItemConflictException.class,()->service.transition(context,project,item.id(),1,WorkItemStatus.BLOCKED,"不同原因",request));assertThrows(WorkItemConflictException.class,()->service.transition(otherContext,project,item.id(),1,WorkItemStatus.BLOCKED,"等待接口",request));var otherItem=service.create(context,new CreateWorkItemCommand(project,"另一个任务"));assertThrows(WorkItemConflictException.class,()->service.transition(context,project,otherItem.id(),1,WorkItemStatus.BLOCKED,"等待接口",request));assertTrue(service.history(context,project,otherItem.id()).isEmpty());assertEquals(WorkItemStatus.TODO,service.get(context,project,otherItem.id()).status());service.transition(context,project,item.id(),2,WorkItemStatus.IN_PROGRESS);var receipt=service.transition(context,project,item.id(),1,WorkItemStatus.BLOCKED,"等待接口",request);assertEquals(2,receipt.version());assertEquals(WorkItemStatus.BLOCKED,receipt.status());assertEquals(2,service.history(context,project,item.id()).size());access.revoke(actor,project);assertThrows(ProjectAccessDeniedException.class,()->service.transition(context,project,item.id(),1,WorkItemStatus.BLOCKED,"等待接口",request));
    }
    @Test void recordsAnOptionalResolutionWhenResumingABlockedItem() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());var actor=new SubjectRef("issuer","resolver",true);var tenant=new TenantId("resolution");var project=new ProjectRef(tenant,"p");var context=new TrustedRequestContext(actor,tenant,"r");access.grant(actor,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));var service=new JdbcWorkItemService(ds,access);var item=service.create(context,new CreateWorkItemCommand(project,"等待接口"));
        service.transition(context,project,item.id(),1,WorkItemStatus.BLOCKED,"接口未开放");assertThrows(WorkItemConflictException.class,()->service.transition(context,project,item.id(),1,WorkItemStatus.IN_PROGRESS,"接口已开放"));var resumed=service.transition(context,project,item.id(),2,WorkItemStatus.IN_PROGRESS,"  接口已开放并验证  ");assertEquals(3,resumed.version());assertEquals("接口已开放并验证",service.history(context,project,item.id()).getLast().reason());assertThrows(IllegalArgumentException.class,()->service.transition(context,project,item.id(),3,WorkItemStatus.DONE,"普通完成不接受恢复说明"));access.revoke(actor,project);assertThrows(ProjectAccessDeniedException.class,()->service.transition(context,project,item.id(),3,WorkItemStatus.BLOCKED,"再次阻塞"));
    }
    @Test void blockingRequiresAReasonAndKeepsAnAuditableHistory() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var actor = new SubjectRef("issuer", "blocker", true); var tenant = new TenantId("blocked-items");
        var project = new ProjectRef(tenant, "p"); var context = new TrustedRequestContext(actor, tenant, "request");
        access.grant(actor, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        var service = new JdbcWorkItemService(ds, access); var item = service.create(context, new CreateWorkItemCommand(project, "等待接口"));
        assertThrows(IllegalArgumentException.class, () -> service.transition(context, project, item.id(), 1, WorkItemStatus.BLOCKED, " "));
        var blocked = service.transition(context, project, item.id(), 1, WorkItemStatus.BLOCKED, "依赖接口尚未开放");
        assertEquals(WorkItemStatus.BLOCKED, blocked.status()); assertEquals(2, blocked.version());
        assertEquals("依赖接口尚未开放", service.history(context, project, item.id()).getFirst().reason());
        assertThrows(WorkItemConflictException.class, () -> service.transition(context, project, item.id(), 1, WorkItemStatus.IN_PROGRESS));
        assertThrows(IllegalArgumentException.class, () -> service.transition(context, project, item.id(), 2, WorkItemStatus.DONE));
        var resumed = service.transition(context, project, item.id(), 2, WorkItemStatus.IN_PROGRESS);
        assertEquals(WorkItemStatus.IN_PROGRESS, resumed.status());
        assertEquals("依赖接口尚未开放", service.history(context, project, item.id()).getFirst().reason());
        assertNull(service.history(context, project, item.id()).getLast().reason());
        access.revoke(actor, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.transition(context, project, item.id(), 3, WorkItemStatus.BLOCKED, "仍有风险"));
    }

    @Test void workItemFiltersApplyBeforePaginationAndUseExactIdentity() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var actor = new SubjectRef("issuer", "filter-user", true); var tenant = new TenantId("item-filter");
        var project = new ProjectRef(tenant, "p"); var context = new TrustedRequestContext(actor, tenant, "r");
        access.grant(actor, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        var service = new JdbcWorkItemService(ds, access, (subject, scope) -> true);
        var wanted = service.create(context, new CreateWorkItemCommand(project, "修复 100% 保存", WorkItemType.DEFECT));
        service.assign(context, project, wanted.id(), 1, new SubjectRef("issuer-a", "alex", true));
        service.updatePlan(context,project,wanted.id(),2,new WorkItemPlan("修复 100% 保存",WorkItemPriority.HIGH,null,java.time.LocalDate.of(2026,12,10)));
        var other = service.create(context, new CreateWorkItemCommand(project, "修复 100x 保存", WorkItemType.DEFECT));
        service.assign(context, project, other.id(), 1, new SubjectRef("issuer-b", "alex", true));
        var filter = new WorkItemFilter(WorkItemType.DEFECT, WorkItemStatus.TODO, "issuer-a", "alex", "100%");
        var plannedPage=service.searchWorkItemsWithPlans(context,project,filter,null,50);assertEquals(wanted.id(),plannedPage.items().getFirst().item().id());assertEquals(WorkItemPriority.HIGH,plannedPage.items().getFirst().priority());assertEquals(java.time.LocalDate.of(2026,12,10),plannedPage.items().getFirst().dueDate());
        var unplanned=service.searchWorkItemsWithPlans(context,project,new WorkItemFilter(null,null,"issuer-b","alex",null),null,50).items().getFirst();assertEquals(other.id(),unplanned.item().id());assertEquals(WorkItemPriority.NORMAL,unplanned.priority());assertNull(unplanned.dueDate());
        var high=service.searchWorkItemsWithPlans(context,project,new WorkItemFilter(null,null,null,null,null,null,WorkItemPriority.HIGH),null,1);assertEquals(wanted.id(),high.items().getFirst().item().id());assertNull(high.nextCursor());var normal=service.searchWorkItemsWithPlans(context,project,new WorkItemFilter(null,null,null,null,null,null,WorkItemPriority.NORMAL),null,1);assertEquals(other.id(),normal.items().getFirst().item().id());
        var date = java.time.LocalDate.of(2026, 12, 10);
        var dateFilter = new WorkItemFilter(null,null,null,null,null,null,WorkItemPriority.HIGH,date,date);
        assertEquals(java.util.List.of(wanted.id()), service.searchWorkItems(context,project,dateFilter,null,1).items().stream().map(WorkItemView::id).toList());
        assertTrue(service.searchWorkItems(context,project,new WorkItemFilter(null,null,null,null,null,null,null,date.plusDays(1),null),null,50).items().isEmpty());
        assertTrue(service.searchWorkItems(context,project,new WorkItemFilter(null,null,null,null,null,null,null,null,date.minusDays(1)),null,50).items().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new WorkItemFilter(null,null,null,null,null,null,null,date,date.minusDays(1)));
        assertEquals(java.util.List.of(wanted.id()), service.searchWorkItems(context, project, filter, null, 50).items().stream().map(WorkItemView::id).toList());
        assertTrue(service.searchWorkItems(context, project, new WorkItemFilter(null, WorkItemStatus.DONE, null, null, null), null, 50).items().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new WorkItemFilter(null, null, null, "alex", null));
        assertThrows(IllegalArgumentException.class, () -> new WorkItemFilter(null, null, null, null, "x".repeat(121)));
        access.revoke(actor, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.searchWorkItems(context, project, filter, null, 50));
        assertThrows(ProjectAccessDeniedException.class, () -> service.searchWorkItemsWithPlans(context, project, filter, null, 50));
    }

    @Test void workItemPagesFilterAcrossWholeProjectAndAreStable() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var actor = new SubjectRef("issuer", "pager", true); var tenant = new TenantId("item-pages");
        var project = new ProjectRef(tenant, "p"); var context = new TrustedRequestContext(actor, tenant, "r");
        access.grant(actor, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM));
        var service = new JdbcWorkItemService(ds, access);
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(ds);
        var oldDefect = new WorkItemId(UUID.randomUUID());
        service.create(context, oldDefect, new CreateWorkItemCommand(project, "较早缺陷", WorkItemType.DEFECT));
        for (int i = 0; i < 105; i++) service.create(context, new CreateWorkItemCommand(project, "任务" + i));
        jdbc.update("UPDATE work_items SET created_at='2026-01-01 00:00:00' WHERE tenant_id=?", tenant.value());
        var filtered = service.workItemPage(context, project, WorkItemType.DEFECT, null, 2);
        assertEquals(oldDefect, service.get(context, project, oldDefect).id());
        assertThrows(IllegalArgumentException.class, () -> service.get(context, project, new WorkItemId(UUID.randomUUID())));
        assertEquals(java.util.List.of(oldDefect), filtered.items().stream().map(WorkItemView::id).toList());
        var seen = new java.util.HashSet<WorkItemId>(); UUID cursor = null; int pages = 0;
        do {
            var page = service.workItemPage(context, project, null, cursor, 50);
            page.items().forEach(item -> assertTrue(seen.add(item.id())));
            if (pages == 0) service.create(context, new CreateWorkItemCommand(project, "分页期间新增"));
            cursor = page.nextCursor(); pages++;
        } while (cursor != null && pages < 5);
        assertEquals(106, seen.size()); assertEquals(3, pages); assertNull(cursor);
        assertThrows(IllegalArgumentException.class, () -> service.workItemPage(context, project, WorkItemType.TASK, oldDefect.value(), 10));
        assertThrows(IllegalArgumentException.class, () -> service.workItemPage(context, project, null, UUID.randomUUID(), 10));
        assertThrows(IllegalArgumentException.class, () -> service.workItemPage(context, project, null, null, 101));
        access.revoke(actor, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.get(context, project, oldDefect));
        assertThrows(ProjectAccessDeniedException.class, () -> service.workItemPage(context, project, null, null, 10));
    }

    @Test void commentPagesRemainStableWhenNewCommentsArriveAndTimestampsTie() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var actor = new SubjectRef("issuer", "pager", true); var tenant = new TenantId("comment-pages");
        var project = new ProjectRef(tenant, "p"); var context = new TrustedRequestContext(actor, tenant, "r");
        access.grant(actor, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        var service = new JdbcWorkItemService(ds, access); var item = service.create(context, new CreateWorkItemCommand(project, "分页"));
        var first = UUID.fromString("00000000-0000-0000-0000-000000000001");
        var second = UUID.fromString("00000000-0000-0000-0000-000000000002");
        var third = UUID.fromString("00000000-0000-0000-0000-000000000003");
        service.addComment(context, project, item.id(), first, "一");
        service.addComment(context, project, item.id(), second, "二");
        service.addComment(context, project, item.id(), third, "三");
        new org.springframework.jdbc.core.JdbcTemplate(ds).update("UPDATE work_item_comments SET created_at='2026-01-01 00:00:00' WHERE tenant_id=?", tenant.value());
        var page = service.commentPage(context, project, item.id(), null, 2);
        assertEquals(java.util.List.of(third, second), page.items().stream().map(WorkItemComment::id).toList());
        assertEquals(second, page.nextCursor());
        service.addComment(context, project, item.id(), UUID.randomUUID(), "后加的评论");
        var next = service.commentPage(context, project, item.id(), page.nextCursor(), 2);
        assertEquals(java.util.List.of(first), next.items().stream().map(WorkItemComment::id).toList());
        assertNull(next.nextCursor());
        assertThrows(IllegalArgumentException.class, () -> service.commentPage(context, project, item.id(), UUID.randomUUID(), 2));
        assertThrows(IllegalArgumentException.class, () -> service.commentPage(context, project, item.id(), null, 101));
        var other = service.create(context, new CreateWorkItemCommand(project, "另一工作项"));
        assertThrows(IllegalArgumentException.class, () -> service.commentPage(context, project, other.id(), second, 2));
        var bulkItem = service.create(context, new CreateWorkItemCommand(project, "大量评论"));
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(ds);
        for (int index = 0; index < 105; index++) {
            jdbc.update("INSERT INTO work_item_comments VALUES (?,?,?,?,?,?,?,?)", tenant.value(), project.localId(), bulkItem.id().value().toString(), UUID.randomUUID().toString(), "记录", "issuer", "pager", java.sql.Timestamp.valueOf("2026-01-01 00:00:00"));
        }
        var seen = new java.util.HashSet<UUID>(); UUID cursor = null; int pages = 0;
        do {
            var part = service.commentPage(context, project, bulkItem.id(), cursor, 50);
            part.items().forEach(comment -> assertTrue(seen.add(comment.id())));
            cursor = part.nextCursor(); pages++;
        } while (cursor != null && pages < 5);
        assertEquals(3, pages); assertEquals(105, seen.size()); assertNull(cursor);
        access.revoke(actor, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.commentPage(context, project, item.id(), second, 2));
    }

    @Test void commentsAreScopedAuthorizedAndIdempotent() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var actor = new SubjectRef("issuer", "commenter", true); var tenant = new TenantId("comments");
        var project = new ProjectRef(tenant, "p"); var context = new TrustedRequestContext(actor, tenant, "request");
        access.grant(actor, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        var service = new JdbcWorkItemService(ds, access); var item = service.create(context, new CreateWorkItemCommand(project, "工作项"));
        var commentId = UUID.randomUUID();
        var created = service.addComment(context, project, item.id(), commentId, "沟通记录");
        assertEquals(created, service.addComment(context, project, item.id(), commentId, "沟通记录"));
        assertThrows(WorkItemConflictException.class, () -> service.addComment(context, project, item.id(), commentId, "不同内容"));
        assertEquals(1, service.comments(context, project, item.id()).size());
        assertEquals("commenter", created.actorSubject());
        assertThrows(IllegalArgumentException.class, () -> service.addComment(context, project, item.id(), UUID.randomUUID(), " "));
        assertThrows(IllegalArgumentException.class, () -> service.addComment(context, project, item.id(), UUID.randomUUID(), "测".repeat(21846)));
        var otherWriter = new SubjectRef("issuer", "other-writer", true); var otherContext = new TrustedRequestContext(otherWriter, tenant, "other");
        access.grant(otherWriter, project, Set.of(ProjectAction.VIEW, ProjectAction.UPDATE_WORK_ITEM));
        assertThrows(WorkItemConflictException.class, () -> service.addComment(otherContext, project, item.id(), commentId, "沟通记录"));
        var reader = new SubjectRef("issuer", "reader", true); var readerContext = new TrustedRequestContext(reader, tenant, "reader");
        access.grant(reader, project, Set.of(ProjectAction.VIEW));
        assertEquals(1, service.comments(readerContext, project, item.id()).size());
        assertThrows(ProjectAccessDeniedException.class, () -> service.addComment(readerContext, project, item.id(), UUID.randomUUID(), "不能写"));
        assertThrows(ProjectAccessDeniedException.class, () -> service.comments(context, new ProjectRef(tenant, "other"), item.id()));
        access.revoke(actor, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.comments(context, project, item.id()));
    }

    @Test void defectHandoffIsAtomicAndReturnsToAnEligibleDeveloper() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()); WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard()); var tenant = new TenantId("handoff"); var project = new ProjectRef(tenant, "p");
        var dev = new SubjectRef("issuer", "dev", true); var qa = new SubjectRef("issuer", "qa", true); var outsider = new SubjectRef("issuer", "outsider", true);
        var dc = new TrustedRequestContext(dev, tenant, "dev"); var qc = new TrustedRequestContext(qa, tenant, "qa");
        access.grant(dev, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        access.grant(qa, project, Set.of(ProjectAction.VIEW, ProjectAction.VERIFY_DEFECT)); access.grant(outsider, project, Set.of(ProjectAction.VIEW));
        var eligibility = new ProjectSubjectEligibilityPort() {
            public boolean canView(SubjectRef s, ProjectRef p) { return canPerform(s, p, ProjectAction.VIEW); }
            public boolean canPerform(SubjectRef s, ProjectRef p, ProjectAction action) { try { var target = new TrustedRequestContext(s, p.tenantId(), "target"); access.requireAccess(target, p, ProjectAction.VIEW); access.requireAccess(target, p, action); return true; } catch (ProjectAccessDeniedException ex) { return false; } }
        };
        var service = new JdbcWorkItemService(ds, access, eligibility);
        var item = service.create(dc, new CreateWorkItemCommand(project, "缺陷", WorkItemType.DEFECT));
        var assigned = service.assign(dc, project, item.id(), 1, dev);
        var started = service.transition(dc, project, item.id(), assigned.version(), WorkItemStatus.IN_PROGRESS);
        assertThrows(IllegalArgumentException.class, () -> service.submitDefectForVerification(dc, project, item.id(), started.version(), outsider));
        assertEquals(started.version(), service.get(dc, project, item.id()).version());
        var ready = service.submitDefectForVerification(dc, project, item.id(), started.version(), qa);
        assertEquals(WorkItemStatus.READY_FOR_TEST, ready.status()); assertEquals("qa", ready.assigneeSubject());
        assertEquals("dev", service.assignmentHistory(dc, project, item.id()).getLast().oldSubject());
        var failed = service.verifyDefect(qc, project, item.id(), ready.version(), DefectVerificationResult.FAIL, "仍失败");
        assertEquals(WorkItemStatus.IN_PROGRESS, failed.status()); assertEquals("dev", failed.assigneeSubject());
        assertThrows(WorkItemConflictException.class, () -> service.submitDefectForVerification(dc, project, item.id(), ready.version(), qa));
        var readyAgain = service.submitDefectForVerification(dc, project, item.id(), failed.version(), qa);
        var withdrawn = service.transition(dc, project, item.id(), readyAgain.version(), WorkItemStatus.IN_PROGRESS, "需要继续修复");
        assertEquals("dev", withdrawn.assigneeSubject());
        var readyAfterWithdrawal = service.submitDefectForVerification(dc, project, item.id(), withdrawn.version(), qa);
        access.revoke(dev, project);
        var failedAfterRevoke = service.verifyDefect(qc, project, item.id(), readyAfterWithdrawal.version(), DefectVerificationResult.FAIL, "仍失败");
        assertNull(failedAfterRevoke.assigneeIssuer());assertNull(failedAfterRevoke.assigneeSubject());
        assertEquals("仍失败",service.defectVerifications(qc,project,item.id()).getLast().notes());
        var lastAssignment=service.assignmentHistory(qc,project,item.id()).getLast();assertEquals("qa",lastAssignment.oldSubject());assertNull(lastAssignment.newSubject());
        access.grant(outsider,project,Set.of(ProjectAction.VIEW,ProjectAction.UPDATE_WORK_ITEM));
        var reassigned=service.assign(new TrustedRequestContext(outsider,tenant,"dispatcher"),project,item.id(),failedAfterRevoke.version(),outsider);
        assertEquals("outsider",reassigned.assigneeSubject());
        var readyWithNewDeveloper=service.submitDefectForVerification(new TrustedRequestContext(outsider,tenant,"dispatcher"),project,item.id(),reassigned.version(),qa);
        access.revoke(outsider,project);access.grant(qa,project,Set.of(ProjectAction.VIEW,ProjectAction.VERIFY_DEFECT,ProjectAction.UPDATE_WORK_ITEM));
        var withdrawnWithoutDeveloper=service.transition(qc,project,item.id(),readyWithNewDeveloper.version(),WorkItemStatus.IN_PROGRESS,"需要继续修复");
        assertNull(withdrawnWithoutDeveloper.assigneeIssuer());assertNull(withdrawnWithoutDeveloper.assigneeSubject());
    }

    @Test void reopeningDefectRestoresDeveloperButRespectsLaterAssignment() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
        var tenant=new TenantId("reopen-defect");var project=new ProjectRef(tenant,"p");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var dev=new SubjectRef("issuer","developer",true);var qa=new SubjectRef("issuer","tester",true);var otherQa=new SubjectRef("issuer","other-tester",true);var manager=new SubjectRef("issuer","manager",true);var chosen=new SubjectRef("issuer","chosen",true);
        access.grant(dev,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));access.grant(qa,project,Set.of(ProjectAction.VIEW,ProjectAction.VERIFY_DEFECT));access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.UPDATE_WORK_ITEM));access.grant(chosen,project,Set.of(ProjectAction.VIEW));
        access.grant(otherQa,project,Set.of(ProjectAction.VIEW,ProjectAction.VERIFY_DEFECT));var dc=new TrustedRequestContext(dev,tenant,"dev");var qc=new TrustedRequestContext(qa,tenant,"qa");var otherQc=new TrustedRequestContext(otherQa,tenant,"other-qa");var mc=new TrustedRequestContext(manager,tenant,"manager");
        var eligibility=new ProjectSubjectEligibilityPort(){public boolean canView(SubjectRef s,ProjectRef p){return canPerform(s,p,ProjectAction.VIEW);}public boolean canPerform(SubjectRef s,ProjectRef p,ProjectAction action){try{var target=new TrustedRequestContext(s,p.tenantId(),"target");access.requireAccess(target,p,ProjectAction.VIEW);access.requireAccess(target,p,action);return true;}catch(ProjectAccessDeniedException denied){return false;}}};
        var service=new JdbcWorkItemService(ds,access,eligibility);
        var first=service.create(dc,new CreateWorkItemCommand(project,"重新打开",WorkItemType.DEFECT));var assigned=service.assign(dc,project,first.id(),first.version(),dev);var started=service.transition(dc,project,first.id(),assigned.version(),WorkItemStatus.IN_PROGRESS);var ready=service.submitDefectForVerification(dc,project,first.id(),started.version(),qa);var done=service.verifyDefect(qc,project,first.id(),ready.version(),DefectVerificationResult.PASS,"通过");
        assertThrows(ProjectAccessDeniedException.class,()->service.transition(otherQc,project,first.id(),done.version(),WorkItemStatus.IN_PROGRESS));var task=service.create(dc,new CreateWorkItemCommand(project,"普通任务"));assertThrows(ProjectAccessDeniedException.class,()->service.transition(qc,project,task.id(),task.version(),WorkItemStatus.IN_PROGRESS));
        var request=UUID.randomUUID();var reopened=service.transition(qc,project,first.id(),done.version(),WorkItemStatus.IN_PROGRESS,"问题仍存在",request);assertEquals("developer",reopened.assigneeSubject());assertEquals(reopened,service.transition(qc,project,first.id(),done.version(),WorkItemStatus.IN_PROGRESS,"问题仍存在",request));assertEquals("问题仍存在",service.history(mc,project,first.id()).getLast().reason());assertEquals("developer",service.assignmentHistory(mc,project,first.id()).getLast().newSubject());
        var second=service.create(dc,new CreateWorkItemCommand(project,"先改派",WorkItemType.DEFECT));var s1=service.assign(dc,project,second.id(),second.version(),dev);var s2=service.transition(dc,project,second.id(),s1.version(),WorkItemStatus.IN_PROGRESS);var s3=service.submitDefectForVerification(dc,project,second.id(),s2.version(),qa);var s4=service.verifyDefect(qc,project,second.id(),s3.version(),DefectVerificationResult.PASS,"通过");var s5=service.assign(mc,project,second.id(),s4.version(),chosen);assertEquals("chosen",service.transition(mc,project,second.id(),s5.version(),WorkItemStatus.IN_PROGRESS).assigneeSubject());
        var third=service.create(dc,new CreateWorkItemCommand(project,"原负责人失权",WorkItemType.DEFECT));var t1=service.assign(dc,project,third.id(),third.version(),dev);var t2=service.transition(dc,project,third.id(),t1.version(),WorkItemStatus.IN_PROGRESS);var t3=service.submitDefectForVerification(dc,project,third.id(),t2.version(),qa);var t4=service.verifyDefect(qc,project,third.id(),t3.version(),DefectVerificationResult.PASS,"通过");access.revoke(dev,project);var without=service.transition(mc,project,third.id(),t4.version(),WorkItemStatus.IN_PROGRESS);assertNull(without.assigneeIssuer());assertNull(without.assigneeSubject());access.revoke(qa,project);assertThrows(ProjectAccessDeniedException.class,()->service.transition(qc,project,first.id(),done.version(),WorkItemStatus.IN_PROGRESS,"问题仍存在",request));
    }
    @Test void defectVerificationRequiresExplicitPermissionAndRecordsOutcomes() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var tenant = new TenantId("verification"); var project = new ProjectRef(tenant, "p");
        var developer = new SubjectRef("issuer", "dev", true); var tester = new SubjectRef("issuer", "qa", true);
        var dc = new TrustedRequestContext(developer, tenant, "dev"); var qc = new TrustedRequestContext(tester, tenant, "qa");
        access.grant(developer, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        access.grant(tester, project, Set.of(ProjectAction.VIEW, ProjectAction.VERIFY_DEFECT));
        var eligibility = new ProjectSubjectEligibilityPort() {
            public boolean canView(SubjectRef s, ProjectRef p) { return canPerform(s, p, ProjectAction.VIEW); }
            public boolean canPerform(SubjectRef s, ProjectRef p, ProjectAction action) { try { access.requireAccess(new TrustedRequestContext(s, p.tenantId(), "target"), p, action); return true; } catch (ProjectAccessDeniedException ex) { return false; } }
        };
        var service = new JdbcWorkItemService(ds, access, eligibility);
        var defect = service.create(dc, new CreateWorkItemCommand(project, "保存失败", WorkItemType.DEFECT));
        var started = service.transition(dc, project, defect.id(), 1, WorkItemStatus.IN_PROGRESS);
        assertThrows(IllegalArgumentException.class, () -> service.transition(dc, project, defect.id(), started.version(), WorkItemStatus.DONE));
        var ready = service.submitDefectForVerification(dc, project, defect.id(), started.version(), tester);
        assertThrows(IllegalArgumentException.class, () -> service.transition(dc, project, defect.id(), ready.version(), WorkItemStatus.IN_PROGRESS));
        assertThrows(IllegalArgumentException.class, () -> service.transition(dc, project, defect.id(), ready.version(), WorkItemStatus.DONE));
        assertThrows(ProjectAccessDeniedException.class, () -> service.verifyDefect(dc, project, defect.id(), ready.version(), DefectVerificationResult.PASS, "已复测"));
        assertThrows(IllegalArgumentException.class, () -> service.verifyDefect(qc, project, defect.id(), ready.version(), DefectVerificationResult.PASS, " "));
        var failed = service.verifyDefect(qc, project, defect.id(), ready.version(), DefectVerificationResult.FAIL, "仍无法保存，测试环境 A");
        assertEquals(WorkItemStatus.IN_PROGRESS, failed.status());
        assertThrows(WorkItemConflictException.class, () -> service.verifyDefect(qc, project, defect.id(), ready.version(), DefectVerificationResult.PASS, "通过"));
        var readyAgain = service.submitDefectForVerification(dc, project, defect.id(), failed.version(), tester);
        var done = service.verifyDefect(qc, project, defect.id(), readyAgain.version(), DefectVerificationResult.PASS, "测试环境 A 保存成功");
        assertEquals(WorkItemStatus.DONE, done.status());
        var events = service.defectVerifications(qc, project, defect.id());
        assertEquals(2, events.size()); assertEquals(DefectVerificationResult.FAIL, events.getFirst().result());
        assertEquals("qa", events.getLast().actorSubject()); assertEquals("测试环境 A 保存成功", events.getLast().notes());
        var task = service.create(dc, new CreateWorkItemCommand(project, "任务"));
        var taskStarted = service.transition(dc, project, task.id(), 1, WorkItemStatus.IN_PROGRESS);
        assertThrows(IllegalArgumentException.class, () -> service.transition(dc, project, task.id(), taskStarted.version(), WorkItemStatus.READY_FOR_TEST));
        assertEquals(WorkItemStatus.DONE, service.transition(dc, project, task.id(), taskStarted.version(), WorkItemStatus.DONE).status());
        var withdrawn = service.create(dc, new CreateWorkItemCommand(project, "需继续修复", WorkItemType.DEFECT));
        service.transition(dc, project, withdrawn.id(), 1, WorkItemStatus.IN_PROGRESS);
        service.submitDefectForVerification(dc, project, withdrawn.id(), 2, tester);
        assertEquals(WorkItemStatus.IN_PROGRESS, service.transition(dc, project, withdrawn.id(), 3, WorkItemStatus.IN_PROGRESS, "发现遗漏").status());
        assertEquals("发现遗漏", service.history(dc, project, withdrawn.id()).getLast().reason());
        access.revoke(tester, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.defectVerifications(qc, project, defect.id()));
    }

    @Test void estimatesAreOptionalAuthorizedVersionedAndAudited() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var actor = new SubjectRef("issuer", "estimator", true); var tenant = new TenantId("estimates");
        var project = new ProjectRef(tenant, "p"); var context = new TrustedRequestContext(actor, tenant, "request");
        access.grant(actor, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        var service = new JdbcWorkItemService(ds, access); var item = service.create(context, new CreateWorkItemCommand(project, "任务"));
        assertNull(service.estimate(context, project, item.id()).hours());
        var next = service.updateEstimate(context, project, item.id(), 1, new java.math.BigDecimal("12.50"));
        assertEquals(2, next.version());
        assertEquals(0, new java.math.BigDecimal("12.50").compareTo(service.estimate(context, project, item.id()).hours()));
        assertThrows(WorkItemConflictException.class, () -> service.updateEstimate(context, project, item.id(), 1, java.math.BigDecimal.ONE));
        assertThrows(IllegalArgumentException.class, () -> service.updateEstimate(context, project, item.id(), 2, new java.math.BigDecimal("-1")));
        assertThrows(IllegalArgumentException.class, () -> service.updateEstimate(context, project, item.id(), 2, new java.math.BigDecimal("1.001")));
        assertThrows(IllegalArgumentException.class, () -> service.updateEstimate(context, project, item.id(), 2, new java.math.BigDecimal("1000000")));
        assertEquals(3, service.updateEstimate(context, project, item.id(), 2, null).version());
        assertNull(service.estimate(context, project, item.id()).hours());
        var history = service.estimateHistory(context, project, item.id());
        assertEquals(2, history.size()); assertNull(history.getFirst().previousHours());
        assertEquals(0, new java.math.BigDecimal("12.50").compareTo(history.getFirst().currentHours()));
        assertNull(history.getLast().currentHours()); assertEquals("estimator", history.getLast().actorSubject());
        var reader = new SubjectRef("issuer", "reader", true); var readerContext = new TrustedRequestContext(reader, tenant, "reader");
        access.grant(reader, project, Set.of(ProjectAction.VIEW));
        assertThrows(ProjectAccessDeniedException.class, () -> service.updateEstimate(readerContext, project, item.id(), 3, java.math.BigDecimal.ONE));
        access.revoke(actor, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.estimate(context, project, item.id()));
    }

    @Test void planUpdatesAreAuthorizedVersionedAndAudited() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var actor = new SubjectRef("issuer", "planner", true); var tenant = new TenantId("planning");
        var project = new ProjectRef(tenant, "p"); var context = new TrustedRequestContext(actor, tenant, "request");
        access.grant(actor, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        var service = new JdbcWorkItemService(ds, access); var item = service.create(context, new CreateWorkItemCommand(project, "原任务"));
        var original = service.plan(context, project, item.id());
        assertEquals(WorkItemPriority.NORMAL, original.plan().priority());
        assertNull(original.plan().startDate());
        var plan = new WorkItemPlan("新任务", WorkItemPriority.HIGH, java.time.LocalDate.parse("2026-11-20"), java.time.LocalDate.parse("2026-11-25"));
        var updated = service.updatePlan(context, project, item.id(), 1, plan);
        assertEquals(2, updated.version()); assertEquals("新任务", updated.title());
        assertEquals(updated, service.create(context, item.id(), new CreateWorkItemCommand(project, "原任务")));
        assertThrows(WorkItemConflictException.class, () -> service.create(context, item.id(), new CreateWorkItemCommand(project, "新任务")));
        assertEquals(plan, service.plan(context, project, item.id()).plan());
        assertThrows(WorkItemConflictException.class, () -> service.updatePlan(context, project, item.id(), 1, plan));
        assertThrows(IllegalArgumentException.class, () -> new WorkItemPlan("任务", WorkItemPriority.NORMAL, java.time.LocalDate.parse("2026-11-25"), java.time.LocalDate.parse("2026-11-20")));
        assertThrows(IllegalArgumentException.class, () -> new WorkItemPlan("任务", WorkItemPriority.NORMAL, java.time.LocalDate.of(999, 12, 31), null));
        assertThrows(IllegalArgumentException.class, () -> new WorkItemPlan("任务", WorkItemPriority.NORMAL, null, java.time.LocalDate.of(10000, 1, 1)));
        var history = service.planHistory(context, project, item.id());
        assertEquals(1, history.size()); assertEquals(original.plan(), history.getFirst().previous()); assertEquals(plan, history.getFirst().current());
        var boundaryItem = service.create(context, new CreateWorkItemCommand(project, "日期边界"));
        var boundaryPlan = new WorkItemPlan("日期边界", WorkItemPriority.NORMAL, java.time.LocalDate.of(1000, 1, 1), java.time.LocalDate.of(9999, 12, 31));
        service.updatePlan(context, project, boundaryItem.id(), 1, boundaryPlan);
        assertEquals(boundaryPlan, service.plan(context, project, boundaryItem.id()).plan());
        var reader = new SubjectRef("issuer", "reader", true); var readerContext = new TrustedRequestContext(reader, tenant, "reader");
        access.grant(reader, project, Set.of(ProjectAction.VIEW));
        assertThrows(ProjectAccessDeniedException.class, () -> service.updatePlan(readerContext, project, item.id(), 2, plan));
        var other = new ProjectRef(tenant, "other");
        assertThrows(ProjectAccessDeniedException.class, () -> service.updatePlan(context, other, item.id(), 2, plan));
        access.revoke(actor, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.plan(context, project, item.id()));
    }

    @Test void defectDetailsAreEditableVersionedAndAudited() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var actor = new SubjectRef("issuer", "editor", true); var tenant = new TenantId("details");
        var project = new ProjectRef(tenant, "p"); var context = new TrustedRequestContext(actor, tenant, "request");
        access.grant(actor, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        var service = new JdbcWorkItemService(ds, access); var item = service.create(context, new CreateWorkItemCommand(project, "保存失败", WorkItemType.DEFECT));
        var details = new WorkItemDetails("说明", "点击保存", "保存成功", "页面无响应");
        assertThrows(IllegalArgumentException.class, () -> new WorkItemDetails("测".repeat(21846), "", "", ""));
        var updated = service.updateDetails(context, project, item.id(), 1, details);
        assertEquals(2, updated.version());
        assertEquals(details, service.details(context, project, item.id()).details());
        assertThrows(WorkItemConflictException.class, () -> service.updateDetails(context, project, item.id(), 1, details));
        var history = service.detailHistory(context, project, item.id());
        assertEquals(1, history.size());
        assertEquals(WorkItemDetails.empty(), history.getFirst().previous());
        assertEquals(details, history.getFirst().current());
        assertEquals("editor", history.getFirst().actorSubject());
        var task = service.create(context, new CreateWorkItemCommand(project, "普通任务"));
        assertThrows(IllegalArgumentException.class, () -> service.updateDetails(context, project, task.id(), 1, details));
        access.revoke(actor, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.details(context, project, item.id()));
    }

    @Test void itemTypeSurvivesRetriesAndStatusUpdates() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var person = new SubjectRef("issuer", "developer", true); var tenant = new TenantId("types");
        var project = new ProjectRef(tenant, "project"); var context = new TrustedRequestContext(person, tenant, "r");
        access.grant(person, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        var service = new JdbcWorkItemService(ds, access); var id = new WorkItemId(UUID.randomUUID());
        var defect = service.create(context, id, new CreateWorkItemCommand(project, "按钮不能保存", WorkItemType.DEFECT));
        assertEquals(WorkItemType.DEFECT, defect.type());
        assertEquals(defect, service.create(context, id, new CreateWorkItemCommand(project, "按钮不能保存", WorkItemType.DEFECT)));
        assertThrows(WorkItemConflictException.class, () -> service.create(context, id, new CreateWorkItemCommand(project, "按钮不能保存", WorkItemType.TASK)));
        assertEquals(WorkItemType.DEFECT, service.transition(context, project, id, 1, WorkItemStatus.IN_PROGRESS).type());
        assertEquals(WorkItemType.DEFECT, service.list(context, project).getFirst().type());
        assertEquals(WorkItemType.TASK, service.create(context, new CreateWorkItemCommand(project, "旧客户端任务")).type());
    }

    @Test void requirementLinksAreVerifiedVersionedAndAudited() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var actor = new SubjectRef("issuer", "manager", true);
        var tenant = new TenantId("link-tenant"); var project = new ProjectRef(tenant, "p");
        var context = new TrustedRequestContext(actor, tenant, "request");
        access.grant(actor, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        UUID requirement = UUID.randomUUID();
        var service = new JdbcWorkItemService(ds, access, (person, scope) -> false,
                (who, scope, id, version) -> { if (!scope.equals(project) || !id.equals(requirement) || (version != 1 && version != 2)) throw new IllegalArgumentException("unavailable"); });
        var item = service.create(context, new CreateWorkItemCommand(project, "实施事项", WorkItemType.DEFECT));
        assertThrows(IllegalArgumentException.class, () -> service.linkRequirement(context, project, item.id(), 1, UUID.randomUUID(), 1));
        var linked = service.linkRequirement(context, project, item.id(), 1, requirement, 1);
        assertEquals(2, linked.version());
        assertEquals(WorkItemType.DEFECT, linked.type());
        assertEquals(requirement, service.requirementLink(context, project, item.id()).requirementId());
        assertThrows(WorkItemConflictException.class, () -> service.linkRequirement(context, project, item.id(), 1, requirement, 2));
        var upgraded = service.linkRequirement(context, project, item.id(), 2, requirement, 2);
        assertEquals(3, upgraded.version());
        assertEquals(2, service.requirementLink(context, project, item.id()).requirementVersion());
        var events = service.requirementLinkHistory(context, project, item.id());
        assertEquals(2, events.size());
        assertEquals(1L, events.get(1).oldRequirementVersion());
        assertEquals(2L, events.get(1).newRequirementVersion());
        assertThrows(WorkItemConflictException.class, () -> service.unlinkRequirement(context, project, item.id(), 2));
        var unlinked = service.unlinkRequirement(context, project, item.id(), 3);
        assertEquals(4, unlinked.version());
        assertNull(service.requirementLink(context, project, item.id()));
        assertEquals(3, service.requirementLinkHistory(context, project, item.id()).size());
        access.revoke(actor, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.requirementLink(context, project, item.id()));
    }

    @Test void assignmentRequiresProjectAccessAndKeepsVersionedAudit() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var actor = new SubjectRef("issuer", "manager", true);
        var target = new SubjectRef("issuer", "developer", true);
        var tenant = new TenantId("assignment-tenant");
        var project = new ProjectRef(tenant, "project");
        var context = new TrustedRequestContext(actor, tenant, "request");
        access.grant(actor, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        var service = new JdbcWorkItemService(ds, access, (person, scope) -> person.equals(target) && scope.equals(project));
        var item = service.create(context, new CreateWorkItemCommand(project, "分派测试", WorkItemType.DEFECT));
        assertThrows(IllegalArgumentException.class, () -> service.assign(context, project, item.id(), 1, new SubjectRef("issuer", "outsider", true)));
        var assigned = service.assign(context, project, item.id(), 1, target);
        assertEquals(2, assigned.version());
        assertEquals(WorkItemType.DEFECT, assigned.type());
        assertEquals("developer", assigned.assigneeSubject());
        assertEquals("developer", service.list(context, project).getFirst().assigneeSubject());
        assertThrows(WorkItemConflictException.class, () -> service.assign(context, project, item.id(), 1, null));
        var cleared = service.assign(context, project, item.id(), 2, null);
        assertNull(cleared.assigneeSubject());
        assertEquals(2, service.assignmentHistory(context, project, item.id()).size());
        access.revoke(actor, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.assign(context, project, item.id(), 3, target));
    }

    @Test void persistsIdempotentlyAndChecksCurrentProjectPermission() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var subject = new SubjectRef("issuer", "alice", true);
        var tenant = new TenantId("tenant-a");
        var project = new ProjectRef(tenant, "project");
        var context = new TrustedRequestContext(subject, tenant, "request");
        access.grant(subject, project, Set.of(ProjectAction.CREATE_WORK_ITEM, ProjectAction.VIEW));
        var service = new JdbcWorkItemService(ds, access);
        var id = new WorkItemId(UUID.randomUUID());
        var command = new CreateWorkItemCommand(project, "交付任务");
        assertEquals(service.create(context, id, command), service.create(context, id, command));
        assertEquals(1, new JdbcWorkItemService(ds, access).list(context, project).size());
        assertThrows(RuntimeException.class, () -> service.create(context, id, new CreateWorkItemCommand(project, "不同内容")));
        var otherSubject = new SubjectRef("issuer", "bob", true);
        access.grant(otherSubject, project, Set.of(ProjectAction.CREATE_WORK_ITEM));
        assertThrows(WorkItemConflictException.class, () -> service.create(new TrustedRequestContext(otherSubject, tenant, "bob"), id, command));
        var other = new ProjectRef(new TenantId("tenant-b"), "project");
        var otherContext = new TrustedRequestContext(subject, other.tenantId(), "other");
        assertThrows(ProjectAccessDeniedException.class, () -> service.list(otherContext, other));
        access.grant(subject, other, Set.of(ProjectAction.CREATE_WORK_ITEM, ProjectAction.VIEW));
        var otherItem = service.create(otherContext, id, new CreateWorkItemCommand(other, "另一租户的任务"));
        assertEquals("另一租户的任务", otherItem.title());
        assertEquals("交付任务", service.list(context, project).getFirst().title());
        assertEquals("另一租户的任务", service.list(otherContext, other).getFirst().title());
        access.revoke(subject, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.list(context, project));
    }

    @Test void statusChangesAreAuthorizedVersionedAuditedAndCanBeReopened() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        WorkItemSchemaMigrator.migrate(ds);
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        var actor = new SubjectRef("issuer", "manager", true);
        var tenant = new TenantId("status-tenant");
        var project = new ProjectRef(tenant, "p");
        var context = new TrustedRequestContext(actor, tenant, "r");
        access.grant(actor, project, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM));
        var service = new JdbcWorkItemService(ds, access);
        var item = service.create(context, new CreateWorkItemCommand(project, "状态测试"));
        assertEquals(WorkItemStatus.TODO, item.status());
        assertThrows(IllegalArgumentException.class, () -> service.transition(context, project, item.id(), 1, WorkItemStatus.DONE));
        var progress = service.transition(context, project, item.id(), 1, WorkItemStatus.IN_PROGRESS);
        assertEquals(2, progress.version());
        assertEquals(progress, service.create(context, item.id(), new CreateWorkItemCommand(project, "状态测试")));
        assertThrows(WorkItemConflictException.class, () -> service.transition(context, project, item.id(), 1, WorkItemStatus.DONE));
        var completed = service.transition(context, project, item.id(), 2, WorkItemStatus.DONE);
        var reopened = service.transition(context, project, item.id(), completed.version(), WorkItemStatus.IN_PROGRESS);
        assertEquals(4, reopened.version());
        assertEquals(3, service.history(context, project, item.id()).size());
        assertEquals(WorkItemStatus.IN_PROGRESS, service.list(context, project).getFirst().status());
        access.revoke(actor, project);
        assertThrows(ProjectAccessDeniedException.class, () -> service.transition(context, project, item.id(), 4, WorkItemStatus.DONE));
        assertThrows(ProjectAccessDeniedException.class, () -> service.history(context, project, item.id()));
    }
}
