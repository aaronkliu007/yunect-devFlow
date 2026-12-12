package com.yunect.devflow.app;

import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.JdbcProjectAccessService;
import com.yunect.devflow.project.internal.JdbcProjectGuestEligibility;
import com.yunect.devflow.project.internal.ProjectSchemaMigrator;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import com.yunect.devflow.workitem.api.CreateWorkItemCommand;
import com.yunect.devflow.workitem.api.WorkItemId;
import com.yunect.devflow.workitem.api.WorkItemOperationConflictException;
import com.yunect.devflow.workitem.api.StandaloneInitialWorkItemPlan;
import com.yunect.devflow.workitem.api.WorkItemPlan;
import com.yunect.devflow.workitem.api.WorkItemPriority;
import com.yunect.devflow.workitem.api.WorkItemStatus;
import com.yunect.devflow.workitem.internal.JdbcWorkItemService;
import com.yunect.devflow.workitem.internal.WorkItemSchemaMigrator;

import static org.junit.jupiter.api.Assertions.*;

/** Tests MySQL privileges only. It does not prove DevFlow routes production data safely. */
@Testcontainers
class ModuleDatabaseIsolationPocTest {
    private static final String PASSWORD = "poc_test_password";
    @Container
    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13")
            .withDatabaseName("poccontrol").withUsername("pocuser").withPassword(PASSWORD);

    @Test void weeklyActionCanRecoverAfterCrossDatabaseLinkFailure() throws Exception {
        for(var schema:List.of("recoverweekly","recoverwork")){
            try(var admin=DriverManager.getConnection(MYSQL.getJdbcUrl(),"root",PASSWORD);var statement=admin.createStatement()){
                statement.execute("CREATE DATABASE `"+schema+"`");statement.execute("CREATE USER '"+schema+"'@'%' IDENTIFIED BY '"+PASSWORD+"'");statement.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON `"+schema+"`.* TO '"+schema+"'@'%'");
            }
            if(schema.equals("recoverweekly"))com.yunect.devflow.weekly.internal.WeeklySchemaMigrator.migrate(source(schema,"root"));else WorkItemSchemaMigrator.migrate(source(schema,"root"));
        }
        var tenant=new TenantId("recovery");var project=new ProjectRef(tenant,"project");var subject=new SubjectRef("iss","owner",true);var actor=new TrustedRequestContext(subject,tenant,"test");
        var weekly=source("recoverweekly","recoverweekly");var workDb=source("recoverwork","recoverwork");var sources=TenantModuleDataSources.withVerifiedMySqlIdentities(Map.of(new TenantModuleDataSources.Key(tenant,"weekly"),weekly,new TenantModuleDataSources.Key(tenant,"work-item"),workDb));
        var access=new com.yunect.devflow.project.internal.InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(subject,project,java.util.Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));
        ProjectSubjectEligibilityPort eligible=(person,p)->person.equals(subject)&&p.equals(project);
        var realItems=new TenantScopedWorkItemQueryService(sources,access);var commands=new TenantScopedWorkItemCommandService(sources,access,eligible,(a,p,id,v)->{});
        var fail=new AtomicBoolean(false);var items=org.mockito.Mockito.mock(com.yunect.devflow.workitem.api.WorkItemQueryService.class,org.mockito.AdditionalAnswers.delegatesTo(realItems));
        org.mockito.Mockito.doAnswer(call->{if(fail.getAndSet(false))throw new IllegalStateException("simulated lookup outage");return realItems.get(call.getArgument(0),call.getArgument(1),call.getArgument(2));}).when(items).get(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
        var window=new com.yunect.devflow.weekly.api.WeeklySnapshotWindow(java.time.ZoneOffset.UTC,java.time.LocalTime.of(9,0),java.time.Duration.ofHours(2));
        var services=new TenantScopedWeeklyServices(sources,access,eligible,items,commands,commands,java.time.Clock.fixed(Instant.parse("2026-11-30T09:30:00Z"),java.time.ZoneOffset.UTC),window,window,false,null);
        var week=java.time.LocalDate.of(2026,11,23);services.savePolicy(actor,project,0,true,"iss","owner",false);services.capture(actor,project,week);services.generate(actor,project,week);
        for(boolean planned:List.of(false,true)){
            var id=java.util.UUID.randomUUID();var request=java.util.UUID.randomUUID();var due=planned?java.time.LocalDate.of(2026,12,4):null;fail.set(true);
            assertThrows(com.yunect.devflow.weekly.internal.WeeklyActionCreationPendingException.class,()->services.createAction(actor,project,week,id,"待跟进事项",request,planned?subject:null,due,planned));
            assertEquals("待跟进事项",realItems.get(actor,project,new WorkItemId(id)).title());assertTrue(services.actions(actor,project,week,false).isEmpty());
            var restored=services.createAction(actor,project,week,id,"待跟进事项",request,planned?subject:null,due,planned);assertEquals(restored,services.createAction(actor,project,week,id,"待跟进事项",request,planned?subject:null,due,planned));
            assertEquals(1,services.actions(actor,project,week,false).stream().filter(action->action.itemId().equals(id)).count());
            services.changeAction(actor,project,week,id,restored.version(),false,java.util.UUID.randomUUID());
        }
        assertEquals(2,new JdbcTemplate(workDb).queryForObject("SELECT COUNT(*) FROM work_items",Integer.class));
    }

    @Test void weeklyReportsUseOnlyTheirTenantResource() throws Exception {
        for(var schema:List.of("weeklya","weeklyb")){
            try(var admin=DriverManager.getConnection(MYSQL.getJdbcUrl(),"root",PASSWORD);var statement=admin.createStatement()){
                statement.execute("CREATE DATABASE `"+schema+"`");statement.execute("CREATE USER '"+schema+"'@'%' IDENTIFIED BY '"+PASSWORD+"'");statement.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON `"+schema+"`.* TO '"+schema+"'@'%'");
            }
            com.yunect.devflow.weekly.internal.WeeklySchemaMigrator.migrate(source(schema,"root"));
        }
        var ta=new TenantId("weekly-a");var tb=new TenantId("weekly-b");var pa=new ProjectRef(ta,"project");var pb=new ProjectRef(tb,"project");
        var sa=new SubjectRef("iss","alice",true);var sb=new SubjectRef("iss","bob",true);var a=new TrustedRequestContext(sa,ta,"test");var b=new TrustedRequestContext(sb,tb,"test");
        var da=source("weeklya","weeklya");var db=source("weeklyb","weeklyb");var sources=TenantModuleDataSources.withVerifiedMySqlIdentities(Map.of(new TenantModuleDataSources.Key(ta,"weekly"),da,new TenantModuleDataSources.Key(tb,"weekly"),db));
        ProjectAccessPort access=(actor,project,action)->{if(!actor.tenantId().equals(project.tenantId()))throw new SecurityException("wrong tenant");};
        ProjectSubjectEligibilityPort eligible=(user,project)->(user.equals(sa)&&project.equals(pa))||(user.equals(sb)&&project.equals(pb));
        var work=org.mockito.Mockito.mock(com.yunect.devflow.workitem.api.WorkItemQueryService.class);org.mockito.Mockito.when(work.statusSummaryV2(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any())).thenReturn(List.of());
        var commands=org.mockito.Mockito.mock(com.yunect.devflow.workitem.api.IdempotentWorkItemCommandService.class);
        new org.springframework.boot.test.context.runner.ApplicationContextRunner().withUserConfiguration(DevFlowCoreConfiguration.WeeklyConfiguration.class)
                .withPropertyValues("devflow.modules.weekly.enabled=true","devflow.project.api.enabled=true","devflow.work-item.api.enabled=true",
                        "devflow.weekly.zone=UTC","devflow.weekly.capture.start=09:00","devflow.weekly.capture.duration=PT2H","devflow.weekly.generation.start=09:00","devflow.weekly.generation.duration=PT2H")
                .withBean(javax.sql.DataSource.class,()->source("weeklya","root")).withBean(ProjectAccessPort.class,()->access)
                .withBean(ProjectSubjectEligibilityPort.class,()->eligible).withBean(com.yunect.devflow.workitem.api.WorkItemQueryService.class,()->work)
                .withBean(com.yunect.devflow.workitem.api.IdempotentWorkItemCommandService.class,()->commands)
                .run(context->{assertNull(context.getStartupFailure());assertEquals(1,context.getBeansOfType(WeeklyProjectOperations.class).size());});
        var window=new com.yunect.devflow.weekly.api.WeeklySnapshotWindow(java.time.ZoneOffset.UTC,java.time.LocalTime.of(9,0),java.time.Duration.ofHours(2));
        var services=new TenantScopedWeeklyServices(sources,access,eligible,work,commands,null,java.time.Clock.fixed(Instant.parse("2026-11-30T09:30:00Z"),java.time.ZoneOffset.UTC),window,window,false,null);
        var week=java.time.LocalDate.of(2026,11,23);services.savePolicy(a,pa,0,true,"iss","alice",false);services.savePolicy(b,pb,0,true,"iss","bob",false);
        var contexts=org.mockito.Mockito.mock(ProjectContextFactory.class);
        org.mockito.Mockito.when(contexts.forProject(org.mockito.ArgumentMatchers.isNull(),org.mockito.ArgumentMatchers.eq(pa))).thenReturn(a);
        org.mockito.Mockito.when(contexts.forProject(org.mockito.ArgumentMatchers.isNull(),org.mockito.ArgumentMatchers.eq(pb))).thenReturn(a);
        var mvc=org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(new WeeklyReportController(contexts,services)).build();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/tenants/weekly-a/projects/project/weekly-reports/policy"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.result.policy.ownerSubject").value("alice"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/tenants/weekly-b/projects/project/weekly-reports/policy"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        var snapshot=services.capture(a,pa,week);assertEquals(snapshot.id(),services.capture(a,pa,week).id());assertNull(services.snapshot(b,pb,week,true));
        var report=services.generate(a,pa,week);var edited=services.update(a,pa,week,report.version(),"已完成开发","");var submitted=services.submit(a,pa,week,edited.version(),java.util.UUID.randomUUID());assertEquals("SUBMITTED",submitted.state());
        assertEquals("SUBMITTED",services.progress(a,pa,week,true).state());assertEquals("SUBMITTED",services.progress(a,pa,week,false).state());
        assertEquals("MISSING_SNAPSHOT",services.progress(b,pb,week,true).state());
        assertNull(services.report(b,pb,week,true));assertThrows(TenantAccessDeniedException.class,()->services.report(a,pb,week,true));
        // A misplaced row must never make tenant A's scheduler process tenant B in A's database.
        new com.yunect.devflow.weekly.internal.JdbcWeeklyPolicy(da,access,eligible).save(b,pb,0,true,"iss","bob",false);
        var scheduler=new TenantWeeklyScheduler(sources,access,eligible,work,java.time.Clock.fixed(Instant.parse("2026-11-30T09:30:00Z"),java.time.ZoneOffset.UTC),window,window,false,null);
        var captured=scheduler.run(sa,false);assertEquals(1,captured.attempted());assertEquals(1,captured.succeeded());assertEquals(0,captured.storesFailed());
        assertEquals(0,new JdbcTemplate(da).queryForObject("SELECT COUNT(*) FROM weekly_capture_attempts WHERE tenant_id='weekly-b'",Integer.class));
        assertEquals(1,new JdbcTemplate(db).queryForObject("SELECT COUNT(*) FROM weekly_capture_attempts WHERE tenant_id='weekly-b'",Integer.class));
        assertEquals("SUBMITTED",services.report(a,pa,week,true).state());assertEquals(0,scheduler.run(sa,false).attempted());
        var offline=org.mockito.Mockito.mock(javax.sql.DataSource.class);org.mockito.Mockito.when(offline.getConnection()).thenThrow(new SQLException("offline"));
        var withOffline=new TenantModuleDataSources(Map.of(new TenantModuleDataSources.Key(ta,"weekly"),da,new TenantModuleDataSources.Key(tb,"weekly"),db,new TenantModuleDataSources.Key(new TenantId("weekly-offline"),"weekly"),offline));
        var retryScheduler=new TenantWeeklyScheduler(withOffline,access,eligible,work,java.time.Clock.fixed(Instant.parse("2026-11-30T09:30:00Z"),java.time.ZoneOffset.UTC),window,window,false,null);
        var retry=retryScheduler.run(sa,true);assertEquals(1,retry.storesFailed());assertEquals(1,retry.succeeded());assertEquals("DRAFT",services.report(b,pb,week,true).state());assertEquals(0,scheduler.run(sa,true).attempted());
        assertDenied(()->{try(var connection=da.getConnection();var statement=connection.createStatement()){statement.executeQuery("SELECT * FROM weeklyb.weekly_project_policies");}});
    }

    @Test
    void realRequirementDesignWorkItemAndAttachmentCrossModuleFlow(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        for(var schema:List.of("flowproj","flowreq","flowwork","flowdesign","flowattach","flowtest","flowrelease","flowpersonal","flowcapacity","flowtime")){
            try(var admin=DriverManager.getConnection(MYSQL.getJdbcUrl(),"root",PASSWORD);var statement=admin.createStatement()){
                statement.execute("CREATE DATABASE `"+schema+"`");statement.execute("CREATE USER '"+schema+"'@'%' IDENTIFIED BY '"+PASSWORD+"'");statement.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON `"+schema+"`.* TO '"+schema+"'@'%'");
            }
            var migration=source(schema,"root");switch(schema){
                case "flowproj" -> ProjectSchemaMigrator.migrate(migration);
                case "flowreq" -> com.yunect.devflow.requirement.internal.RequirementSchemaMigrator.migrate(migration);
                case "flowwork" -> WorkItemSchemaMigrator.migrate(migration);
                case "flowdesign" -> com.yunect.devflow.design.internal.DesignArtifactSchemaMigrator.migrate(migration);
                case "flowattach" -> com.yunect.devflow.attachment.internal.AttachmentSchemaMigrator.migrate(migration);
                case "flowtest" -> com.yunect.devflow.test.internal.TestManagementSchemaMigrator.migrate(migration);
                case "flowrelease" -> com.yunect.devflow.release.internal.ReleaseSchemaMigrator.migrate(migration);
                case "flowpersonal" -> com.yunect.devflow.personal.internal.PersonalSchemaMigrator.migrateTenant(migration);
                case "flowcapacity" -> com.yunect.devflow.capacity.internal.CapacitySchemaMigrator.migrate(migration);
                case "flowtime" -> com.yunect.devflow.time.internal.TimeSchemaMigrator.migrate(migration);
            }
        }
        var tenant=new TenantId("flow");var project=new ProjectRef(tenant,"project");var subject=new SubjectRef("iss","owner",true);var actor=new TrustedRequestContext(subject,tenant,"test");
        var proj=source("flowproj","flowproj");var req=source("flowreq","flowreq");var work=source("flowwork","flowwork");var design=source("flowdesign","flowdesign");var attachment=source("flowattach","flowattach");
        var sources=TenantModuleDataSources.withVerifiedMySqlIdentities(Map.of(new TenantModuleDataSources.Key(tenant,"project"),proj,new TenantModuleDataSources.Key(tenant,"requirement"),req,new TenantModuleDataSources.Key(tenant,"work-item"),work,new TenantModuleDataSources.Key(tenant,"design-artifact"),design,new TenantModuleDataSources.Key(tenant,"attachments"),attachment,new TenantModuleDataSources.Key(tenant,"test-management"),source("flowtest","flowtest"),new TenantModuleDataSources.Key(tenant,"release"),source("flowrelease","flowrelease"),new TenantModuleDataSources.Key(tenant,"personal-workbench"),source("flowpersonal","flowpersonal"),new TenantModuleDataSources.Key(tenant,"capacity"),source("flowcapacity","flowcapacity"),new TenantModuleDataSources.Key(tenant,"time"),source("flowtime","flowtime")));
        TenantRegistryPort registry=id->Optional.of(new TenantRecord(id,id.value(),TenantStatus.ACTIVE,Instant.EPOCH,Instant.EPOCH));TenantMembershipPort members=(s,t)->s.equals(subject)&&t.equals(tenant);
        var access=new TenantScopedProjectAccess(sources,registry,members,ds->new JdbcProjectGuestEligibility(ds,registry,members));var eligibility=new TenantScopedProjectSubjectEligibility(sources,registry,members,ds->new JdbcProjectGuestEligibility(ds,registry,members));
        for(var action:List.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM,ProjectAction.MANAGE_TEST_CASES,ProjectAction.EXECUTE_TESTS,ProjectAction.MANAGE_PROJECT,ProjectAction.LOG_TIME,ProjectAction.VIEW_PROJECT_TIME))new JdbcTemplate(proj).update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),project.localId(),subject.issuer(),subject.subject(),action.name());
        var requirements=new TenantScopedRequirementService(sources,access);var requirement=java.util.UUID.randomUUID();requirements.create(actor,requirement,project,"需求","");
        var designs=new TenantScopedDesignArtifacts(sources,access,requirements,eligibility);var artifact=java.util.UUID.randomUUID();designs.create(actor,project,artifact,requirement,1,"设计","https://example.com/design","");
        assertThrows(IllegalArgumentException.class,()->designs.create(actor,project,java.util.UUID.randomUUID(),java.util.UUID.randomUUID(),1,"无效设计","https://example.com/design",""));
        var items=new TenantScopedWorkItemQueryService(sources,access);var commands=new TenantScopedWorkItemCommandService(sources,access,eligibility,(a,p,id,version)->requirements.getVersion(a,p,id,version));
        var item=commands.create(actor,new CreateWorkItemCommand(project,"开发任务"));commands.linkRequirement(actor,project,item.id(),item.version(),requirement,1);
        assertEquals(requirement,commands.requirementLink(actor,project,item.id()).requirementId());
        var current=items.get(actor,project,item.id());commands.assign(actor,project,item.id(),current.version(),subject);
        var plans=new TenantScopedProjectCapacityPlans(sources,access,eligibility);var date=java.time.LocalDate.of(2026,12,3);var planRequest=java.util.UUID.randomUUID();
        var plan=plans.save(actor,project,subject,date,planRequest,0,new java.math.BigDecimal("6.00"),"开发任务");assertEquals(plan,plans.save(actor,project,subject,date,planRequest,0,new java.math.BigDecimal("6.00"),"开发任务"));assertEquals(0,new java.math.BigDecimal("6.00").compareTo(plans.mine(actor,project,date).plannedHours()));
        var time=new TenantScopedTimeEntryService(sources,access,items);time.record(actor,project,new com.yunect.devflow.time.api.TimeEntryCommand(java.util.UUID.randomUUID(),item.id(),date,new java.math.BigDecimal("4.00"),"开发",""));
        var clock=java.time.Clock.fixed(java.time.Instant.parse("2026-12-04T09:30:00Z"),java.time.ZoneOffset.UTC);var window=new com.yunect.devflow.capacity.api.DailyCaptureWindow(java.time.ZoneOffset.UTC,java.time.LocalTime.of(9,0),java.time.Duration.ofHours(2));
        var snapshots=new TenantScopedCapacitySnapshots(sources,access,plans,time,clock,window);snapshots.save(actor,project,java.util.UUID.randomUUID(),0,true);
        var snapshot=snapshots.capture(actor,project,date);assertEquals(snapshot.id(),snapshots.capture(actor,project,date).id());assertEquals(1,snapshot.members().size());assertEquals(0,new java.math.BigDecimal("6.00").compareTo(snapshot.members().getFirst().plannedHours()));assertEquals(0,new java.math.BigDecimal("4.00").compareTo(snapshot.members().getFirst().reportedHours()));
        var deferred=new TenantScopedDeferredWork(sources,access,items);var deferRequest=java.util.UUID.randomUUID();deferred.set(subject,tenant.value(),project.localId(),item.id().value(),deferRequest,true);deferred.set(subject,tenant.value(),project.localId(),item.id().value(),deferRequest,true);
        assertTrue(deferred.find(subject,tenant.value(),project.localId(),List.of(item.id().value())).contains(item.id().value()));
        var resumeOn=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).plusDays(2);var scheduledRequest=java.util.UUID.randomUUID();deferred.set(subject,tenant.value(),project.localId(),item.id().value(),scheduledRequest,true,resumeOn);assertEquals(resumeOn,deferred.states(subject,tenant.value(),project.localId(),List.of(item.id().value())).get(item.id().value()).resumeOn());deferred.set(subject,tenant.value(),project.localId(),item.id().value(),scheduledRequest,true,resumeOn);
        assertThrows(ProjectAccessDeniedException.class,()->deferred.set(new SubjectRef("iss","other",true),tenant.value(),project.localId(),item.id().value(),java.util.UUID.randomUUID(),true));
        var versions=new TenantScopedProjectReleaseVersionService(sources,access);var release=java.util.UUID.randomUUID();versions.create(actor,project,release,"v1.0",null);
        var targets=new TenantScopedRequirementTargetVersionService(sources,access,requirements,versions);targets.change(actor,project,requirement,1,0,java.util.UUID.randomUUID(),release,1L);
        assertEquals(1,targets.references(actor,project,release,null,10).items().size());
        @SuppressWarnings("unchecked") org.springframework.beans.factory.ObjectProvider<com.yunect.devflow.requirement.api.RequirementReadPort> requirementProvider=org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class);org.mockito.Mockito.when(requirementProvider.getIfAvailable()).thenReturn(requirements);
        var tests=new TenantScopedTestManagement(sources,access,eligibility,requirementProvider);var caseId=java.util.UUID.randomUUID();var execution=java.util.UUID.randomUUID();
        tests.create(actor,project,caseId,"验证需求","执行步骤","预期结果",requirement,1L);assertEquals(1,tests.requirementCaseSummary(actor,project,requirement,1).currentVersion());
        assertEquals("PASS",tests.execute(actor,project,caseId,execution,1,"PASS","").result());
        var reviews=new TenantScopedReleaseReviews(sources,access,versions);reviews.record(actor,project,release,1,java.util.UUID.randomUUID(),"APPROVED","测试通过","");
        assertEquals(1,reviews.list(actor,project,release,null,10).items().size());
        var env=org.mockito.Mockito.mock(org.springframework.core.env.Environment.class);org.mockito.Mockito.when(env.getRequiredProperty("devflow.attachments.local-root")).thenReturn(root.toString());org.mockito.Mockito.when(env.getProperty("devflow.attachments.max-bytes",Long.class,10485760L)).thenReturn(1024L);
        var files=new TenantScopedWorkItemAttachments(sources,access,items,env);var attachmentId=java.util.UUID.randomUUID();files.upload(actor,project,attachmentId,item.id().value(),org.yunect.foundation.file.FileUpload.fromBytes("notes.txt","text/plain","done".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        try(var content=files.open(actor,project,attachmentId).content()){assertEquals("done",new String(content.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));}
        new JdbcTemplate(proj).update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action='VIEW'",tenant.value(),project.localId(),subject.issuer(),subject.subject());
        assertThrows(ProjectAccessDeniedException.class,()->files.open(actor,project,attachmentId));assertThrows(ProjectAccessDeniedException.class,()->designs.findCurrent(actor,project,artifact));
        assertThrows(ProjectAccessDeniedException.class,()->deferred.find(subject,tenant.value(),project.localId(),List.of(item.id().value())));
        assertThrows(ProjectAccessDeniedException.class,()->plans.list(actor,project,date));
        assertThrows(ProjectAccessDeniedException.class,()->snapshots.get(actor,project,date));
        assertDenied(()->{try(var c=design.getConnection();var s=c.createStatement()){s.executeQuery("SELECT * FROM flowreq.requirement_heads");}});
    }

    @Test
    void requirementAttachmentsUseTenantDatabaseAndFileScope(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        for(var schema:List.of("attacha","attachb")){
            try(var admin=DriverManager.getConnection(MYSQL.getJdbcUrl(),"root",PASSWORD);var statement=admin.createStatement()){
                statement.execute("CREATE DATABASE `"+schema+"`");statement.execute("CREATE USER '"+schema+"'@'%' IDENTIFIED BY '"+PASSWORD+"'");statement.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON `"+schema+"`.* TO '"+schema+"'@'%'");
            }
            com.yunect.devflow.attachment.internal.AttachmentSchemaMigrator.migrate(source(schema,"root"));
        }
        var a=new TenantId("a");var b=new TenantId("b");var pa=new ProjectRef(a,"same");var pb=new ProjectRef(b,"same");
        var alice=new TrustedRequestContext(new SubjectRef("iss","alice",true),a,"a");var bob=new TrustedRequestContext(new SubjectRef("iss","bob",true),b,"b");
        var da=source("attacha","attacha");var db=source("attachb","attachb");var sources=TenantModuleDataSources.withVerifiedMySqlIdentities(Map.of(new TenantModuleDataSources.Key(a,"attachments"),da,new TenantModuleDataSources.Key(b,"attachments"),db));
        var enabled=new AtomicBoolean(true);ProjectAccessPort access=(actor,p,action)->{new TenantBoundaryGuard().requireTenant(actor,p.tenantId());if(!enabled.get())throw new ProjectAccessDeniedException("revoked");};
        var requirements=org.mockito.Mockito.mock(com.yunect.devflow.requirement.api.RequirementReadPort.class);var env=org.mockito.Mockito.mock(org.springframework.core.env.Environment.class);
        org.mockito.Mockito.when(env.getRequiredProperty("devflow.attachments.local-root")).thenReturn(root.toString());org.mockito.Mockito.when(env.getProperty("devflow.attachments.max-bytes",Long.class,10485760L)).thenReturn(1024L);
        var attachments=new TenantScopedRequirementAttachments(sources,access,requirements,env);var id=java.util.UUID.randomUUID();var requirement=java.util.UUID.randomUUID();
        attachments.upload(alice,pa,id,requirement,1,org.yunect.foundation.file.FileUpload.fromBytes("a.txt","text/plain","alpha".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        attachments.upload(bob,pb,id,requirement,1,org.yunect.foundation.file.FileUpload.fromBytes("b.txt","text/plain","bravo".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        try(var content=attachments.open(alice,pa,id).content()){assertEquals("alpha",new String(content.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));}
        attachments.delete(alice,pa,id,java.util.UUID.randomUUID());try(var content=attachments.open(bob,pb,id).content()){assertEquals("bravo",new String(content.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));}
        var items=org.mockito.Mockito.mock(com.yunect.devflow.workitem.api.WorkItemQueryService.class);var work=new TenantScopedWorkItemAttachments(sources,access,items,env);var item=java.util.UUID.randomUUID();
        var executions=org.mockito.Mockito.mock(com.yunect.devflow.test.api.TestExecutionReadPort.class);var evidence=new TenantScopedTestEvidence(sources,access,executions,env);var testCase=java.util.UUID.randomUUID();var execution=java.util.UUID.randomUUID();
        var fileA=org.yunect.foundation.file.FileUpload.fromBytes("a.txt","text/plain","work-a".getBytes(java.nio.charset.StandardCharsets.UTF_8));var fileB=org.yunect.foundation.file.FileUpload.fromBytes("b.txt","text/plain","work-b".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        work.upload(alice,pa,id,item,fileA);work.upload(bob,pb,id,item,fileB);
        evidence.upload(alice,pa,id,testCase,execution,org.yunect.foundation.file.FileUpload.fromBytes("a.txt","text/plain","test-a".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        evidence.upload(bob,pb,id,testCase,execution,org.yunect.foundation.file.FileUpload.fromBytes("b.txt","text/plain","test-b".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        try(var content=work.open(alice,pa,id).content()){assertEquals("work-a",new String(content.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));}
        try(var content=evidence.open(alice,pa,id).content()){assertEquals("test-a",new String(content.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));}
        work.delete(alice,pa,id,java.util.UUID.randomUUID());evidence.delete(alice,pa,id,java.util.UUID.randomUUID());
        try(var content=work.open(bob,pb,id).content()){assertEquals("work-b",new String(content.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));}
        try(var content=evidence.open(bob,pb,id).content()){assertEquals("test-b",new String(content.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));}
        assertThrows(TenantAccessDeniedException.class,()->work.open(alice,pb,id));assertThrows(TenantAccessDeniedException.class,()->evidence.open(alice,pb,id));
        assertThrows(TenantAccessDeniedException.class,()->attachments.open(alice,pb,id));enabled.set(false);assertThrows(ProjectAccessDeniedException.class,()->attachments.open(bob,pb,id));
        assertThrows(ProjectAccessDeniedException.class,()->work.open(bob,pb,id));assertThrows(ProjectAccessDeniedException.class,()->evidence.open(bob,pb,id));
        assertDenied(()->{try(var c=da.getConnection();var s=c.createStatement()){s.executeQuery("SELECT * FROM attachb.attachment_reservations");}});
    }

    @Test
    void designReviewsUseTheProjectTenantsDesignStore() throws Exception {
        for(var schema:List.of("designa","designb")){
            try(var admin=DriverManager.getConnection(MYSQL.getJdbcUrl(),"root",PASSWORD);var statement=admin.createStatement()){
                statement.execute("CREATE DATABASE `"+schema+"`");statement.execute("CREATE USER '"+schema+"'@'%' IDENTIFIED BY '"+PASSWORD+"'");statement.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON `"+schema+"`.* TO '"+schema+"'@'%'");
            }
            com.yunect.devflow.design.internal.DesignArtifactSchemaMigrator.migrate(source(schema,"root"));
        }
        var a=new TenantId("a");var b=new TenantId("b");var pa=new ProjectRef(a,"same");var pb=new ProjectRef(b,"same");
        var alice=new TrustedRequestContext(new SubjectRef("iss","alice",true),a,"a");var bob=new TrustedRequestContext(new SubjectRef("iss","bob",true),b,"b");
        var da=source("designa","designa");var db=source("designb","designb");var sources=TenantModuleDataSources.withVerifiedMySqlIdentities(Map.of(new TenantModuleDataSources.Key(a,"design-artifact"),da,new TenantModuleDataSources.Key(b,"design-artifact"),db));
        var enabled=new AtomicBoolean(true);ProjectAccessPort access=(actor,p,action)->{new TenantBoundaryGuard().requireTenant(actor,p.tenantId());if(!enabled.get())throw new ProjectAccessDeniedException("revoked");};
        var requirements=org.mockito.Mockito.mock(com.yunect.devflow.requirement.api.RequirementReadPort.class);
        var designs=new TenantScopedDesignArtifacts(sources,access,requirements,(subject,project)->true);var id=java.util.UUID.randomUUID();var requirement=java.util.UUID.randomUUID();var review=java.util.UUID.randomUUID();
        designs.create(alice,pa,id,requirement,1,"设计 A","https://example.com/a","");designs.create(bob,pb,id,requirement,1,"设计 B","https://example.com/b","");
        assertEquals("设计 A",designs.findCurrent(alice,pa,id).title());assertEquals("设计 B",designs.findCurrent(bob,pb,id).title());
        designs.requestReview(alice,pa,id,review,1,alice.subject());designs.requestReview(bob,pb,id,review,1,bob.subject());
        designs.submitReview(alice,pa,review,java.util.UUID.randomUUID(),"APPROVED","");
        assertEquals("COMPLETED",designs.reviewHistory(alice,pa,id,null,10).items().getFirst().status());assertEquals("PENDING",designs.myReview(bob,pb,review).status());
        assertThrows(TenantAccessDeniedException.class,()->designs.findCurrent(alice,pb,id));enabled.set(false);assertThrows(ProjectAccessDeniedException.class,()->designs.findCurrent(bob,pb,id));
        assertDenied(()->{try(var c=da.getConnection();var s=c.createStatement()){s.executeQuery("SELECT * FROM designb.design_artifact_heads");}});
    }

    @Test
    void businessCodeLinksUseOnlyTheCurrentTenantCodeStore() throws Exception {
        for (var schema : List.of("linkacode", "linkbcode")) {
            try (var admin = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", PASSWORD); var statement = admin.createStatement()) {
                statement.execute("CREATE DATABASE `" + schema + "`");
                statement.execute("CREATE USER '" + schema + "'@'%' IDENTIFIED BY '" + PASSWORD + "'");
                statement.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON `" + schema + "`.* TO '" + schema + "'@'%'");
            }
            com.yunect.devflow.code.internal.CodeReferenceSchemaMigrator.migrate(source(schema,"root"));
        }
        var a=new TenantId("a");var b=new TenantId("b");var projectA=new ProjectRef(a,"same");var projectB=new ProjectRef(b,"same");
        var alice=new TrustedRequestContext(new SubjectRef("iss","alice",true),a,"a");var bob=new TrustedRequestContext(new SubjectRef("iss","bob",true),b,"b");
        var dsA=source("linkacode","linkacode");var dsB=source("linkbcode","linkbcode");var object=java.util.UUID.randomUUID();var linkA=java.util.UUID.randomUUID();var linkB=java.util.UUID.randomUUID();
        for(var values:List.of(new Object[]{dsA,a,linkA,"revision-a"},new Object[]{dsB,b,linkB,"revision-b"})){
            try(var connection=((javax.sql.DataSource)values[0]).getConnection();var statement=connection.createStatement()){
                statement.execute("SET FOREIGN_KEY_CHECKS=0");
                try(var insert=connection.prepareStatement("INSERT INTO code_business_object_links (id,tenant_id,project_id,object_type,object_id,event_id,revision,commit_url,repository_url,created_at) VALUES (?,?,?,'REQ',?,?,?,'https://git.example/commit','https://git.example/repo',UTC_TIMESTAMP(6))")){
                    insert.setString(1,values[2].toString());insert.setString(2,((TenantId)values[1]).value());insert.setString(3,"same");insert.setString(4,object.toString());insert.setString(5,java.util.UUID.randomUUID().toString());insert.setString(6,(String)values[3]);insert.executeUpdate();
                }
            }
        }
        var sources=TenantModuleDataSources.withVerifiedMySqlIdentities(Map.of(new TenantModuleDataSources.Key(a,"code-reference"),dsA,new TenantModuleDataSources.Key(b,"code-reference"),dsB));
        var links=new TenantScopedBusinessCodeLinks(sources);
        var enabled=new AtomicBoolean(true);
        ProjectAccessPort access=(actor,project,action)->{new TenantBoundaryGuard().requireTenant(actor,project.tenantId());if(!enabled.get())throw new ProjectAccessDeniedException("revoked");};
        var repositories=new TenantScopedProjectRepositories(sources,access);var repository=java.util.UUID.randomUUID();
        repositories.add(alice,projectA,repository,"A repo","https://git.example/a");repositories.add(bob,projectB,repository,"B repo","https://git.example/b");
        assertEquals("A repo",repositories.list(alice,projectA).items().getFirst().name());assertEquals("B repo",repositories.page(bob,projectB,null,10,"").items().getFirst().name());
        var archive=java.util.UUID.randomUUID();repositories.archive(alice,projectA,repository,archive);repositories.archive(alice,projectA,repository,archive);
        assertTrue(repositories.list(alice,projectA).items().isEmpty());assertEquals(1,repositories.history(alice,projectA,null,10,"").items().size());assertEquals(1,repositories.list(bob,projectB).items().size());
        assertThrows(TenantAccessDeniedException.class,()->repositories.list(alice,projectB));enabled.set(false);assertThrows(ProjectAccessDeniedException.class,()->repositories.list(bob,projectB));enabled.set(true);
        var workItems=org.mockito.Mockito.mock(com.yunect.devflow.workitem.api.WorkItemQueryService.class);
        var references=new TenantScopedCodeReferences(sources,access,workItems);var item=java.util.UUID.randomUUID();var refId=java.util.UUID.randomUUID();
        references.create(alice,projectA,item,refId,"https://git.example/a","a".repeat(40),"https://git.example/a/commit");
        references.create(bob,projectB,item,refId,"https://git.example/b","b".repeat(40),"https://git.example/b/commit");
        assertEquals("a".repeat(40),references.page(alice,projectA,item,null,10).items().getFirst().revision());
        assertEquals("b".repeat(40),references.page(bob,projectB,item,null,10).items().getFirst().revision());
        var refRequest=java.util.UUID.randomUUID();references.revoke(alice,projectA,item,refId,refRequest,"误关联");references.revoke(alice,projectA,item,refId,refRequest,"误关联");
        assertNotNull(references.page(alice,projectA,item,null,10).items().getFirst().revokedAt());assertNull(references.page(bob,projectB,item,null,10).items().getFirst().revokedAt());
        assertThrows(TenantAccessDeniedException.class,()->references.page(alice,projectB,item,null,10));enabled.set(false);assertThrows(ProjectAccessDeniedException.class,()->references.page(bob,projectB,item,null,10));enabled.set(true);
        var pipelineRepo=java.util.UUID.randomUUID();var repoUrl="https://git.example/team/repo";var revision="c".repeat(40);
        repositories.add(alice,projectA,pipelineRepo,"Pipeline A",repoUrl);repositories.add(bob,projectB,pipelineRepo,"Pipeline B",repoUrl);
        var bindings=new TenantScopedGitLabBindings(sources,access);
        var bindingA=bindings.create(alice,projectA,pipelineRepo,42);
        var bindingB=bindings.create(bob,projectB,pipelineRepo,42);
        assertEquals(bindingA.binding(),bindings.get(alice,projectA,pipelineRepo));assertEquals(bindingB.binding(),bindings.get(bob,projectB,pipelineRepo));
        assertThrows(TenantAccessDeniedException.class,()->bindings.get(alice,projectB,pipelineRepo));enabled.set(false);assertThrows(ProjectAccessDeniedException.class,()->bindings.get(bob,projectB,pipelineRepo));enabled.set(true);
        var hook=new GitLabWebhookFilter(new TenantScopedGitLabWebhook(sources,access));
        var hookBody=("{\"object_kind\":\"push\",\"project_id\":42,\"project\":{\"web_url\":\""+repoUrl+"\"},\"ref\":\"refs/heads/main\",\"total_commits_count\":1,\"commits\":[{\"id\":\""+revision+"\",\"url\":\""+repoUrl+"/-/commit/"+revision+"\",\"message\":\"update\"}]}").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var correctHook=new org.springframework.mock.web.MockHttpServletRequest("POST","/hooks/gitlab/a/"+bindingA.binding().id());correctHook.addHeader("X-Gitlab-Token",bindingA.secret());correctHook.addHeader("X-Gitlab-Event","Push Hook");correctHook.addHeader("Idempotency-Key","routed-event");correctHook.setContentType("application/json");correctHook.setContent(hookBody);var hookResponse=new org.springframework.mock.web.MockHttpServletResponse();hook.doFilter(correctHook,hookResponse,new org.springframework.mock.web.MockFilterChain());assertEquals(200,hookResponse.getStatus());
        var replayHook=new org.springframework.mock.web.MockHttpServletRequest("POST","/hooks/gitlab/a/"+bindingA.binding().id());replayHook.addHeader("X-Gitlab-Token",bindingA.secret());replayHook.addHeader("X-Gitlab-Event","Push Hook");replayHook.addHeader("Idempotency-Key","routed-event");replayHook.setContentType("application/json");replayHook.setContent(hookBody);var replayResponse=new org.springframework.mock.web.MockHttpServletResponse();hook.doFilter(replayHook,replayResponse,new org.springframework.mock.web.MockFilterChain());assertEquals(200,replayResponse.getStatus());
        var wrongTenant=new org.springframework.mock.web.MockHttpServletRequest("POST","/hooks/gitlab/b/"+bindingA.binding().id());wrongTenant.addHeader("X-Gitlab-Token",bindingA.secret());var wrongResponse=new org.springframework.mock.web.MockHttpServletResponse();hook.doFilter(wrongTenant,wrongResponse,new org.springframework.mock.web.MockFilterChain());assertEquals(403,wrongResponse.getStatus());
        var noTenant=new org.springframework.mock.web.MockHttpServletRequest("POST","/hooks/gitlab/"+bindingA.binding().id());noTenant.addHeader("X-Gitlab-Token",bindingA.secret());var noTenantResponse=new org.springframework.mock.web.MockHttpServletResponse();hook.doFilter(noTenant,noTenantResponse,new org.springframework.mock.web.MockFilterChain());assertEquals(403,noTenantResponse.getStatus());
        var events=new TenantScopedGitLabEvents(sources,access);var eventA=events.page(alice,projectA,pipelineRepo,null,50).items().getFirst();
        assertEquals(1,events.commits(alice,projectA,pipelineRepo,eventA.id()).size());assertTrue(events.page(bob,projectB,pipelineRepo,null,50).items().isEmpty());
        assertThrows(TenantAccessDeniedException.class,()->events.page(alice,projectB,pipelineRepo,null,50));
        assertThrows(com.yunect.devflow.code.internal.CodeReferenceConflictException.class,()->events.commits(bob,projectB,pipelineRepo,eventA.id()));
        enabled.set(false);assertThrows(ProjectAccessDeniedException.class,()->events.page(alice,projectA,pipelineRepo,null,50));enabled.set(true);
        var pipelineRevision="d".repeat(40);var pipelineBody=("{\"object_kind\":\"pipeline\",\"project\":{\"id\":42,\"web_url\":\""+repoUrl+"\"},\"object_attributes\":{\"id\":3,\"sha\":\""+pipelineRevision+"\",\"ref\":\"main\",\"status\":\"success\",\"url\":\""+repoUrl+"/-/pipelines/3\"}}").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var pipelineHook=new org.springframework.mock.web.MockHttpServletRequest("POST","/hooks/gitlab/a/"+bindingA.binding().id());pipelineHook.addHeader("X-Gitlab-Token",bindingA.secret());pipelineHook.addHeader("X-Gitlab-Event","Pipeline Hook");pipelineHook.addHeader("Idempotency-Key","pipeline-routed");pipelineHook.setContentType("application/json");pipelineHook.setContent(pipelineBody);var pipelineResponse=new org.springframework.mock.web.MockHttpServletResponse();hook.doFilter(pipelineHook,pipelineResponse,new org.springframework.mock.web.MockFilterChain());assertEquals(200,pipelineResponse.getStatus());
        assertEquals(1,new com.yunect.devflow.code.internal.GitLabPipelineEvents(dsA,access).list(alice,projectA,pipelineRepo,pipelineRevision).items().size());assertTrue(new com.yunect.devflow.code.internal.GitLabPipelineEvents(dsB,access).list(bob,projectB,pipelineRepo,pipelineRevision).items().isEmpty());
        new com.yunect.devflow.code.internal.GitLabPipelineEvents(dsA,access).capture(bindingA.binding().id(),bindingA.secret(),"event-a",new com.yunect.devflow.code.internal.GitLabPipelineEvents.Input(42,repoUrl,1,revision,"main","success",repoUrl+"/-/pipelines/1"));
        new com.yunect.devflow.code.internal.GitLabPipelineEvents(dsB,access).capture(bindingB.binding().id(),bindingB.secret(),"event-b",new com.yunect.devflow.code.internal.GitLabPipelineEvents.Input(42,repoUrl,2,revision,"main","failed",repoUrl+"/-/pipelines/2"));
        var pipelines=new TenantScopedGitLabPipelineQuery(sources,access);
        assertEquals(1,pipelines.list(alice,projectA,pipelineRepo,revision).items().getFirst().pipelineId());assertEquals(2,pipelines.list(bob,projectB,pipelineRepo,revision).items().getFirst().pipelineId());
        assertThrows(TenantAccessDeniedException.class,()->pipelines.list(alice,projectB,pipelineRepo,revision));enabled.set(false);assertThrows(ProjectAccessDeniedException.class,()->pipelines.list(bob,projectB,pipelineRepo,revision));enabled.set(true);
        var commitUrl=repoUrl+"/-/commit/"+revision;var pushA=new com.yunect.devflow.code.internal.GitLabPushIngestor(dsA,access).capture(bindingA.binding().id(),bindingA.secret(),"push-a",42,repoUrl,"refs/heads/main",1,List.of(new com.yunect.devflow.code.internal.GitLabPushIngestor.Commit(revision,commitUrl,"change")));
        var pushB=new com.yunect.devflow.code.internal.GitLabPushIngestor(dsB,access).capture(bindingB.binding().id(),bindingB.secret(),"push-b",42,repoUrl,"refs/heads/main",1,List.of(new com.yunect.devflow.code.internal.GitLabPushIngestor.Commit(revision,commitUrl,"change")));
        var autoRevision="e".repeat(40);var autoCommit=new com.yunect.devflow.code.internal.GitLabPushIngestor.Commit(autoRevision,repoUrl+"/-/commit/"+autoRevision,"完成 REQ-123");
        new com.yunect.devflow.code.internal.GitLabPushIngestor(dsA,access).capture(bindingA.binding().id(),bindingA.secret(),"auto-a",42,repoUrl,"refs/heads/main",1,List.of(autoCommit));
        new com.yunect.devflow.code.internal.GitLabPushIngestor(dsB,access).capture(bindingB.binding().id(),bindingB.secret(),"auto-b",42,repoUrl,"refs/heads/main",1,List.of(autoCommit));
        var reqA=java.util.UUID.randomUUID();var reqB=java.util.UUID.randomUUID();var requirement=org.mockito.Mockito.mock(com.yunect.devflow.requirement.api.RequirementReadPort.class);
        org.mockito.Mockito.when(requirement.findByPublicNumber(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.eq(projectA),org.mockito.ArgumentMatchers.eq(123L))).thenReturn(reqA);
        org.mockito.Mockito.when(requirement.findByPublicNumber(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.eq(projectB),org.mockito.ArgumentMatchers.eq(123L))).thenReturn(reqB);
        @SuppressWarnings("unchecked") org.springframework.beans.factory.ObjectProvider<com.yunect.devflow.requirement.api.RequirementReadPort> reqProvider=org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class);
        @SuppressWarnings("unchecked") org.springframework.beans.factory.ObjectProvider<com.yunect.devflow.workitem.api.WorkItemQueryService> itemProvider=org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class);
        @SuppressWarnings("unchecked") org.springframework.beans.factory.ObjectProvider<com.yunect.devflow.test.api.TestCaseSearchPort> caseProvider=org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class);
        @SuppressWarnings("unchecked") org.springframework.beans.factory.ObjectProvider<com.yunect.devflow.design.api.DesignArtifactSearchPort> designProvider=org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class);
        org.mockito.Mockito.when(reqProvider.getIfAvailable()).thenReturn(requirement);var env=org.mockito.Mockito.mock(org.springframework.core.env.Environment.class);
        org.mockito.Mockito.when(env.getRequiredProperty("devflow.gitlab.auto-link.issuer")).thenReturn("iss");org.mockito.Mockito.when(env.getRequiredProperty("devflow.gitlab.auto-link.subject")).thenReturn("bot");
        var scheduler=new TenantGitLabAutoLinkSchedulerConfiguration(sources,access,itemProvider,reqProvider,caseProvider,designProvider,env);scheduler.link();scheduler.link();
        assertEquals(1,links.list(alice,projectA,"REQ",reqA,null,10).items().size());assertEquals(1,links.list(bob,projectB,"REQ",reqB,null,10).items().size());
        assertTrue(links.list(alice,projectA,"REQ",reqB,null,10).items().isEmpty());assertTrue(links.list(bob,projectB,"REQ",reqA,null,10).items().isEmpty());
        var before="1".repeat(40);var included="2".repeat(40);var missing="3".repeat(40);var after="4".repeat(40);
        var partial=new com.yunect.devflow.code.internal.GitLabPushIngestor.Commit(included,repoUrl+"/-/commit/"+included,"included");
        var missingA=new com.yunect.devflow.code.internal.GitLabPushIngestor(dsA,access).capture(bindingA.binding().id(),bindingA.secret(),"partial-a",42,repoUrl,"refs/heads/main",2,List.of(partial),before,after);
        var missingB=new com.yunect.devflow.code.internal.GitLabPushIngestor(dsB,access).capture(bindingB.binding().id(),bindingB.secret(),"partial-b",42,repoUrl,"refs/heads/main",2,List.of(partial),before,after);
        com.yunect.devflow.code.internal.GitLabBackfillService.Source compare=(repositoryUrl,gitlabId,from,to)->List.of(new com.yunect.devflow.code.internal.GitLabBackfillService.VerifiedCommit(included,"included"),new com.yunect.devflow.code.internal.GitLabBackfillService.VerifiedCommit(missing,"recovered REQ-123"));
        var recovery=new TenantScopedGitLabBackfill(sources,access,compare);
        assertThrows(TenantAccessDeniedException.class,()->recovery.recover(alice,projectB,pipelineRepo,missingB.id()));
        assertEquals(1,recovery.recover(alice,projectA,pipelineRepo,missingA.id()).added());assertEquals(0,recovery.recover(alice,projectA,pipelineRepo,missingA.id()).added());
        assertEquals(2,events.commits(alice,projectA,pipelineRepo,missingA.id()).size());assertEquals(1,events.commits(bob,projectB,pipelineRepo,missingB.id()).size());
        org.mockito.Mockito.when(env.getRequiredProperty("devflow.gitlab.auto-backfill.issuer")).thenReturn("iss");org.mockito.Mockito.when(env.getRequiredProperty("devflow.gitlab.auto-backfill.subject")).thenReturn("bot");
        var backfillScheduler=new TenantGitLabAutoBackfillConfiguration(sources,access,compare,env);backfillScheduler.recover();backfillScheduler.recover();
        assertEquals(2,events.commits(bob,projectB,pipelineRepo,missingB.id()).size());
        var workRef=java.util.UUID.randomUUID();references.create(alice,projectA,item,workRef,repoUrl,revision,commitUrl);references.create(bob,projectB,item,workRef,repoUrl,revision,commitUrl);
        new JdbcTemplate(dsA).update("UPDATE code_references SET source='GITLAB_WEBHOOK',source_event_id=? WHERE id=?",pushA.id().toString(),workRef.toString());
        new JdbcTemplate(dsB).update("UPDATE code_references SET source='GITLAB_WEBHOOK',source_event_id=? WHERE id=?",pushB.id().toString(),workRef.toString());
        assertEquals(1,pipelines.forReference(alice,projectA,item,workRef,references).items().getFirst().pipelineId());
        assertEquals(2,pipelines.forReference(bob,projectB,item,workRef,references).items().getFirst().pipelineId());
        assertThrows(TenantAccessDeniedException.class,()->pipelines.forReference(alice,projectB,item,workRef,references));
        var linkedA=java.util.UUID.randomUUID();var linkedB=java.util.UUID.randomUUID();
        for(var values:List.of(new Object[]{dsA,a,linkedA,pushA.id()},new Object[]{dsB,b,linkedB,pushB.id()})){
            new JdbcTemplate((javax.sql.DataSource)values[0]).update("INSERT INTO code_business_object_links (id,tenant_id,project_id,object_type,object_id,event_id,revision,commit_url,repository_url,created_at) VALUES (?,?,?,'REQ',?,?,?,?,?,UTC_TIMESTAMP(6))",values[2].toString(),((TenantId)values[1]).value(),"same",object.toString(),values[3].toString(),revision,commitUrl,repoUrl);
        }
        assertEquals(1,pipelines.forBusinessReference(alice,projectA,"REQ",object,linkedA,links,()->access.requireAccess(alice,projectA,ProjectAction.VIEW)).items().getFirst().pipelineId());
        assertEquals(2,pipelines.forBusinessReference(bob,projectB,"REQ",object,linkedB,links,()->access.requireAccess(bob,projectB,ProjectAction.VIEW)).items().getFirst().pipelineId());
        references.revoke(alice,projectA,item,workRef,java.util.UUID.randomUUID(),"误关联");
        assertThrows(com.yunect.devflow.code.internal.CodeReferenceConflictException.class,()->pipelines.forReference(alice,projectA,item,workRef,references));
        links.revoke(bob,projectB,"REQ",object,linkedB,java.util.UUID.randomUUID(),"误关联",()->access.requireAccess(bob,projectB,ProjectAction.VIEW));
        assertThrows(com.yunect.devflow.code.internal.CodeReferenceConflictException.class,()->pipelines.forBusinessReference(bob,projectB,"REQ",object,linkedB,links,()->access.requireAccess(bob,projectB,ProjectAction.VIEW)));
        enabled.set(false);assertThrows(ProjectAccessDeniedException.class,()->pipelines.forReference(bob,projectB,item,workRef,references));enabled.set(true);
        assertEquals("revision-a",links.list(alice,projectA,"REQ",object,null,10).items().stream().filter(row->row.id().equals(linkA)).findFirst().orElseThrow().revision());
        assertEquals("revision-b",links.list(bob,projectB,"REQ",object,null,10).items().stream().filter(row->row.id().equals(linkB)).findFirst().orElseThrow().revision());
        assertThrows(TenantAccessDeniedException.class,()->links.list(alice,projectB,"REQ",object,null,10));
        var request=java.util.UUID.randomUUID();links.revoke(alice,projectA,"REQ",object,linkA,request,"关联错误",()->{});links.revoke(alice,projectA,"REQ",object,linkA,request,"关联错误",()->{});
        assertNotNull(links.list(alice,projectA,"REQ",object,null,10).items().stream().filter(row->row.id().equals(linkA)).findFirst().orElseThrow().revokedAt());
        assertNull(links.list(bob,projectB,"REQ",object,null,10).items().stream().filter(row->row.id().equals(linkB)).findFirst().orElseThrow().revokedAt());
        bindings.revoke(alice,projectA,bindingA.binding().id());bindings.revoke(alice,projectA,bindingA.binding().id());
        assertNull(bindings.get(alice,projectA,pipelineRepo));assertNotNull(bindings.get(bob,projectB,pipelineRepo));
        assertThrows(SecurityException.class,()->new com.yunect.devflow.code.internal.GitLabBindingService(dsA,access).authenticate(bindingA.binding().id(),bindingA.secret()));
        assertEquals(bindingB.binding(),new com.yunect.devflow.code.internal.GitLabBindingService(dsB,access).authenticate(bindingB.binding().id(),bindingB.secret()));
        assertDenied(()->{try(var c=dsA.getConnection();var s=c.createStatement()){s.executeQuery("SELECT * FROM linkbcode.code_business_object_links");}});
    }

    @Test
    void testCaseSearchUsesTheCurrentTenantResourceAndRechecksProjectAccess() throws Exception {
        for (String schema : List.of("searchatest", "searchbtest")) {
            try (var admin = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", PASSWORD);
                 var statement = admin.createStatement()) {
                statement.execute("CREATE DATABASE `" + schema + "`");
                statement.execute("CREATE USER '" + schema + "'@'%' IDENTIFIED BY '" + PASSWORD + "'");
                statement.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON `" + schema + "`.* TO '" + schema + "'@'%'");
            }
            com.yunect.devflow.test.internal.TestManagementSchemaMigrator.migrate(source(schema, "root"));
        }
        var tenantA = new TenantId("tenant-a"); var tenantB = new TenantId("tenant-b");
        var projectA = new ProjectRef(tenantA, "same"); var projectB = new ProjectRef(tenantB, "same");
        var alice = new TrustedRequestContext(new SubjectRef("issuer", "alice", true), tenantA, "a");
        var bob = new TrustedRequestContext(new SubjectRef("issuer", "bob", true), tenantB, "b");
        var allowed = new AtomicBoolean(true);
        ProjectAccessPort access = (actor, project, action) -> {
            new TenantBoundaryGuard().requireTenant(actor, project.tenantId());
            if (!allowed.get()) throw new ProjectAccessDeniedException("revoked");
        };
        var sourceA = source("searchatest", "searchatest"); var sourceB = source("searchbtest", "searchbtest");
        var sources = TenantModuleDataSources.withVerifiedMySqlIdentities(Map.of(
                new TenantModuleDataSources.Key(tenantA, "test-management"), sourceA,
                new TenantModuleDataSources.Key(tenantB, "test-management"), sourceB));
        var id = java.util.UUID.randomUUID();
        new com.yunect.devflow.test.internal.TestManagementService(sourceA, access, (a,p,i,v)->{}).create(alice, projectA, id, "租户甲测试", "steps", "expected", null, null);
        new com.yunect.devflow.test.internal.TestManagementService(sourceB, access, (a,p,i,v)->{}).create(bob, projectB, id, "租户乙测试", "steps", "expected", null, null);
        var cases = new TenantScopedTestCaseSearch(sources, access);
        assertEquals("租户甲测试", cases.findCurrent(alice, projectA, id).title());
        assertEquals("租户乙测试", cases.findCurrent(bob, projectB, id).title());
        assertEquals(1, cases.searchCases(alice, projectA, null, 10, "CASE-1").items().size());
        assertEquals(id, cases.findByPublicNumber(alice, projectA, cases.publicNumber(alice, projectA, id)));
        assertEquals(1, cases.publicNumbers(alice, projectA, List.of(id)).size());
        assertThrows(TenantAccessDeniedException.class, () -> cases.findCurrent(alice, projectB, id));
        allowed.set(false);
        assertThrows(ProjectAccessDeniedException.class, () -> cases.searchCases(alice, projectA, null, 10, "测试"));
    }

    @Test
    void separateTenantModuleAccountsCannotReadWriteOrChangeOtherSchemas() throws Exception {
        var schemas = List.of("pocaproj", "pocawork", "pocbproj", "pocbwork");
        try (var admin = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", PASSWORD);
             var statement = admin.createStatement()) {
            for (var schema : schemas) {
                statement.execute("CREATE DATABASE `" + schema + "`");
                statement.execute("CREATE TABLE `" + schema + "`.sample (id INT PRIMARY KEY)");
                statement.execute("CREATE USER '" + schema + "'@'%' IDENTIFIED BY '" + PASSWORD + "'");
                statement.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON `" + schema + "`.* TO '" + schema + "'@'%'");
            }
        }
        for (var owner : schemas) {
            try (Connection account = DriverManager.getConnection(MYSQL.getJdbcUrl().replace("/poccontrol", "/" + owner), owner, PASSWORD);
                 var statement = account.createStatement()) {
                assertEquals(1, statement.executeUpdate("INSERT INTO `" + owner + "`.sample VALUES (1)"));
                try (var rows = statement.executeQuery("SELECT id FROM `" + owner + "`.sample")) {
                    assertTrue(rows.next());
                    assertEquals(1, rows.getInt(1));
                }
                assertDenied(() -> statement.execute("CREATE TABLE `" + owner + "`.unauthorized (id INT)"));
                for (var other : schemas) {
                    if (other.equals(owner)) continue;
                    assertDenied(() -> statement.executeQuery("SELECT id FROM `" + other + "`.sample"));
                    assertDenied(() -> statement.executeUpdate("INSERT INTO `" + other + "`.sample VALUES (2)"));
                    assertDenied(() -> statement.executeUpdate("UPDATE `" + other + "`.sample SET id=3"));
                    assertDenied(() -> statement.execute("CREATE TABLE `" + other + "`.unauthorized (id INT)"));
                }
            }
        }
    }

    @Test
    void realProjectAndWorkItemMigrationsRunWithSeparatedRestrictedAccounts() throws Exception {
        var schemas = List.of("realaproj", "realawork", "realareq", "realatime", "realarel", "realbproj", "realbwork", "realbreq", "realbtime", "realbrel", "realabase", "realbbase");
        try (var admin = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", PASSWORD);
             var statement = admin.createStatement()) {
            for (var schema : schemas) {
                statement.execute("CREATE DATABASE `" + schema + "`");
                statement.execute("CREATE USER '" + schema + "'@'%' IDENTIFIED BY '" + PASSWORD + "'");
                statement.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON `" + schema + "`.* TO '" + schema + "'@'%'");
                var migration = source(schema, "root");
                if (schema.endsWith("proj")) ProjectSchemaMigrator.migrate(migration);
                else if (schema.endsWith("work")) WorkItemSchemaMigrator.migrate(migration);
                else if (schema.endsWith("req")) com.yunect.devflow.requirement.internal.RequirementSchemaMigrator.migrate(migration);
                else if (schema.endsWith("rel")) com.yunect.devflow.release.internal.ReleaseSchemaMigrator.migrate(migration);
                else if (schema.endsWith("base")) com.yunect.devflow.baseline.internal.BaselineSchemaMigrator.migrate(migration);
                else com.yunect.devflow.time.internal.TimeSchemaMigrator.migrate(migration);
            }
        }
        var tenantA = new TenantId("tenant-a");
        var tenantB = new TenantId("tenant-b");
        var alice = new SubjectRef("issuer", "alice", true);
        var bob = new SubjectRef("issuer", "bob", true);
        var carol = new SubjectRef("issuer", "carol", true);
        var reviewer = new SubjectRef("issuer", "reviewer", true);
        var projectA = new ProjectRef(tenantA, "same-project");
        var projectB = new ProjectRef(tenantB, "same-project");
        var registry = (TenantRegistryPort) id -> Optional.of(new TenantRecord(id, id.value(), TenantStatus.ACTIVE, Instant.EPOCH, Instant.EPOCH));
        var aliceActive = new AtomicBoolean(true);
        var bobActive = new AtomicBoolean(true);
        var membership = (TenantMembershipPort) (subject, tenant) -> (aliceActive.get() && subject.equals(alice) && tenant.equals(tenantA)) || ((subject.equals(carol)||subject.equals(reviewer)) && tenant.equals(tenantA)) || (bobActive.get() && subject.equals(bob) && tenant.equals(tenantB));
        var projectDsA = source("realaproj", "realaproj");
        var projectDsB = source("realbproj", "realbproj");
        var workDsA = source("realawork", "realawork");
        var workDsB = source("realbwork", "realbwork");
        var reqDsA = source("realareq", "realareq");
        var reqDsB = source("realbreq", "realbreq");
        for (var entry : List.of(new Object[]{projectDsA, tenantA, alice}, new Object[]{projectDsB, tenantB, bob})) {
            var jdbc = new JdbcTemplate((javax.sql.DataSource) entry[0]);
            var tenant = (TenantId) entry[1];
            var subject = (SubjectRef) entry[2];
            for (var action : List.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM, ProjectAction.UPDATE_WORK_ITEM, ProjectAction.MANAGE_PROJECT, ProjectAction.EDIT_REQUIREMENT, ProjectAction.LOG_TIME, ProjectAction.VIEW_PROJECT_TIME, ProjectAction.MANAGE_PROJECT_TIME, ProjectAction.VIEW_PROJECT_BASELINE, ProjectAction.MANAGE_PROJECT_BASELINE))
                jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "same-project", subject.issuer(), subject.subject(), action.name());
        }
        var actorA = new TrustedRequestContext(alice, tenantA, "a");
        var actorB = new TrustedRequestContext(bob, tenantB, "b");
        var sources = TenantModuleDataSources.withVerifiedMySqlIdentities(Map.of(
                new TenantModuleDataSources.Key(tenantA, "project"), projectDsA,
                new TenantModuleDataSources.Key(tenantA, "work-item"), workDsA,
                new TenantModuleDataSources.Key(tenantA, "requirement"), reqDsA,
                new TenantModuleDataSources.Key(tenantA, "time"), source("realatime", "realatime"),
                new TenantModuleDataSources.Key(tenantA, "release"), source("realarel", "realarel"),
                new TenantModuleDataSources.Key(tenantB, "project"), projectDsB,
                new TenantModuleDataSources.Key(tenantB, "work-item"), workDsB,
                new TenantModuleDataSources.Key(tenantB, "requirement"), reqDsB,
                new TenantModuleDataSources.Key(tenantB, "time"), source("realbtime", "realbtime"),
                new TenantModuleDataSources.Key(tenantB, "release"), source("realbrel", "realbrel")));
        var routedAccess = new TenantScopedProjectAccess(sources, registry, membership,
                ds -> new JdbcProjectGuestEligibility(ds, registry, membership));
        TenantAdministrationPort tenantAdmin = (ctx, tenant) -> {
            new TenantBoundaryGuard().requireTenant(ctx, tenant);
            if (!membership.isAllowed(ctx.subject(), tenant)) throw new TenantAccessDeniedException("not a member");
        };
        var directory = new TenantScopedProjectDirectory(sources, registry, membership, tenantAdmin,
                ds -> new JdbcProjectGuestEligibility(ds, registry, membership));
        var directoryA = new ProjectRef(tenantA, "directory-test");
        var directoryB = new ProjectRef(tenantB, "directory-test");
        directory.create(actorA, directoryA, "A directory");
        directory.create(actorB, directoryB, "B directory");
        assertEquals("A directory", directory.get(actorA, directoryA).name());
        assertEquals("B directory", directory.get(actorB, directoryB).name());
        assertEquals("A directory", directory.listPage(actorA, tenantA, null, 10).items().getFirst().name());
        directory.replacePermissions(actorA, directoryA, carol, java.util.Set.of(ProjectAction.VIEW), 0);
        assertTrue(directory.memberPermissions(actorA, directoryA, carol).permissions().contains(ProjectAction.VIEW));
        assertTrue(directory.memberPermissions(actorB, directoryB, carol).permissions().isEmpty());
        assertEquals(1, directory.history(actorA, directoryA).size());
        assertTrue(directory.history(actorB, directoryB).isEmpty());
        var invitations = new TenantScopedProjectInvitations(sources, registry, membership,
                ds -> new JdbcProjectGuestEligibility(ds, registry, membership));
        var invitationOne = java.util.UUID.randomUUID();
        var expiry = Instant.now().plusSeconds(3600);
        invitations.invite(actorA, directoryA, invitationOne, bob, tenantB, java.util.Set.of(ProjectAction.VIEW), expiry);
        var directoryA2 = new ProjectRef(tenantA, "directory-z");
        directory.create(actorA, directoryA2, "Second directory");
        var invitationTwo = java.util.UUID.randomUUID();
        invitations.invite(actorA, directoryA2, invitationTwo, bob, tenantB, java.util.Set.of(ProjectAction.VIEW), expiry);
        var inbox = invitations.incomingPage(actorB, tenantB, null, 1);
        assertEquals(directoryA, inbox.items().getFirst().project());
        assertNotNull(inbox.nextCursor());
        var inboxNext = invitations.incomingPage(actorB, tenantB, inbox.nextCursor(), 1);
        assertEquals(directoryA2, inboxNext.items().getFirst().project());
        assertNull(inboxNext.nextCursor());
        assertThrows(TenantAccessDeniedException.class, () -> invitations.incomingPage(actorA, tenantB, null, 10));
        assertEquals(InvitationStatus.ACCEPTED, invitations.accept(actorB, directoryA, invitationOne).status());
        assertEquals("A directory", directory.get(new TrustedRequestContext(bob, tenantA, "guest"), directoryA).name());
        invitations.revoke(actorA, directoryA, invitationOne);
        assertThrows(ProjectAccessDeniedException.class, () -> directory.get(new TrustedRequestContext(bob, tenantA, "guest"), directoryA));
        bobActive.set(false);
        assertThrows(TenantAccessDeniedException.class, () -> invitations.incomingPage(actorB, tenantB, null, 10));
        bobActive.set(true);
        assertThrows(TenantAccessDeniedException.class, () -> directory.get(actorA, directoryB));
        assertThrows(TenantAccessDeniedException.class, () -> directory.list(actorA, tenantB));
        aliceActive.set(false);
        assertThrows(ProjectAccessDeniedException.class, () -> directory.get(actorA, directoryA));
        aliceActive.set(true);
        routedAccess.requireAccess(actorA, projectA, ProjectAction.VIEW);
        routedAccess.requireAccess(actorB, projectB, ProjectAction.VIEW);
        assertThrows(TenantAccessDeniedException.class, () -> routedAccess.requireAccess(actorA, projectB, ProjectAction.VIEW));
        assertThrows(ProjectAccessDeniedException.class, () -> routedAccess.requireAccess(new TrustedRequestContext(bob, tenantA, "wrong-member"), projectA, ProjectAction.VIEW));
        aliceActive.set(false);
        assertThrows(ProjectAccessDeniedException.class, () -> routedAccess.requireAccess(actorA, projectA, ProjectAction.VIEW));
        aliceActive.set(true);
        var iterations = new TenantScopedProjectIterationService(sources, routedAccess);
        var routedIterationId = java.util.UUID.randomUUID();
        var start = java.time.LocalDate.of(2026, 12, 1);
        var end = java.time.LocalDate.of(2026, 12, 14);
        iterations.create(actorA, projectA, routedIterationId, "Tenant A iteration", start, end);
        iterations.create(actorB, projectB, routedIterationId, "Tenant B iteration", start, end);
        assertEquals("Tenant A iteration", iterations.get(actorA, projectA, routedIterationId).name());
        assertEquals("Tenant B iteration", iterations.get(actorB, projectB, routedIterationId).name());
        iterations.transition(actorA, projectA, routedIterationId, 1, java.util.UUID.randomUUID(), "ACTIVE");
        assertEquals("PLANNED", iterations.get(actorB, projectB, routedIterationId).status());
        assertThrows(TenantAccessDeniedException.class, () -> iterations.get(actorA, projectB, routedIterationId));
        aliceActive.set(false);
        assertThrows(ProjectAccessDeniedException.class, () -> iterations.list(actorA, projectA, null, 10));
        aliceActive.set(true);
        var versions = new TenantScopedProjectReleaseVersionService(sources, routedAccess);
        var routedVersionId = java.util.UUID.randomUUID();
        versions.create(actorA, projectA, routedVersionId, "A version", java.time.LocalDate.of(2026,12,31));
        versions.create(actorB, projectB, routedVersionId, "B version", java.time.LocalDate.of(2027,1,1));
        assertEquals("A version", versions.get(actorA, projectA, routedVersionId).name());
        assertEquals("B version", versions.get(actorB, projectB, routedVersionId).name());
        versions.transition(actorA, projectA, routedVersionId, 1, java.util.UUID.randomUUID(), "RELEASED");
        assertEquals("PLANNED", versions.get(actorB, projectB, routedVersionId).status());
        assertThrows(TenantAccessDeniedException.class, () -> versions.get(actorA, projectB, routedVersionId));
        aliceActive.set(false);
        assertThrows(ProjectAccessDeniedException.class, () -> versions.list(actorA, projectA, null, 10));
        aliceActive.set(true);
        var reviewVersion=java.util.UUID.randomUUID();
        versions.create(actorA,projectA,reviewVersion,"A review version",null);versions.create(actorB,projectB,reviewVersion,"B review version",null);
        var reviews=new TenantScopedReleaseReviews(sources,routedAccess,versions);
        var reviewId=java.util.UUID.randomUUID();
        var reviewed=reviews.record(actorA,projectA,reviewVersion,1,reviewId,"APPROVED","ready","");
        assertEquals(reviewed,reviews.record(actorA,projectA,reviewVersion,1,reviewId,"APPROVED","ready",""));
        assertEquals(1,reviews.list(actorA,projectA,reviewVersion,null,10).items().size());
        assertTrue(reviews.list(actorB,projectB,reviewVersion,null,10).items().isEmpty());
        var eligibility=new TenantScopedProjectSubjectEligibility(sources,registry,membership,ds->new JdbcProjectGuestEligibility(ds,registry,membership));
        new JdbcTemplate(projectDsA).update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenantA.value(),projectA.localId(),reviewer.issuer(),reviewer.subject(),"VIEW");
        assertTrue(eligibility.canView(reviewer,projectA));
        assertFalse(eligibility.canPerform(reviewer,projectA,ProjectAction.MANAGE_PROJECT));
        assertFalse(eligibility.canView(reviewer,projectB));
        var reviewAssignments=new TenantScopedReleaseAssignments(sources,routedAccess,versions,eligibility);
        var assignmentId=java.util.UUID.randomUUID();
        reviewAssignments.assign(actorA,projectA,reviewVersion,1,assignmentId,reviewer.issuer(),reviewer.subject(),"review","",null);
        reviewAssignments.assign(actorB,projectB,reviewVersion,1,assignmentId,bob.issuer(),bob.subject(),"review","",null);
        var releaseReviewerActor=new TrustedRequestContext(reviewer,tenantA,"reviewer");
        new JdbcTemplate(projectDsA).update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action='VIEW'",tenantA.value(),projectA.localId(),reviewer.issuer(),reviewer.subject());
        assertThrows(ProjectAccessDeniedException.class,()->reviewAssignments.respond(releaseReviewerActor,projectA,assignmentId,java.util.UUID.randomUUID(),"APPROVED","done"));
        assertEquals(1,reviewAssignments.summary(actorA,projectA,reviewVersion).pending());
        new JdbcTemplate(projectDsA).update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenantA.value(),projectA.localId(),reviewer.issuer(),reviewer.subject(),"VIEW");
        reviewAssignments.respond(releaseReviewerActor,projectA,assignmentId,java.util.UUID.randomUUID(),"APPROVED","done");
        assertEquals(1,reviewAssignments.summary(actorA,projectA,reviewVersion).approved());
        assertEquals(1,reviewAssignments.summary(actorB,projectB,reviewVersion).pending());
        new JdbcTemplate(projectDsA).update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action='VIEW'",tenantA.value(),projectA.localId(),reviewer.issuer(),reviewer.subject());
        assertThrows(TenantAccessDeniedException.class,()->reviews.list(actorA,projectB,reviewVersion,null,10));
        aliceActive.set(false);
        assertThrows(ProjectAccessDeniedException.class,()->reviewAssignments.get(actorA,projectA,assignmentId));
        aliceActive.set(true);
        var milestones=new TenantScopedProjectMilestoneService(sources,routedAccess);
        var routedMilestoneId=java.util.UUID.randomUUID();var milestoneDate=java.time.LocalDate.of(2026,12,31);
        milestones.create(actorA,projectA,routedMilestoneId,"A milestone",milestoneDate);
        milestones.create(actorB,projectB,routedMilestoneId,"B milestone",milestoneDate);
        assertEquals("A milestone",milestones.get(actorA,projectA,routedMilestoneId).name());
        assertEquals("B milestone",milestones.get(actorB,projectB,routedMilestoneId).name());
        assertThrows(TenantAccessDeniedException.class,()->milestones.get(actorA,projectB,routedMilestoneId));
        var accessA = new JdbcProjectAccessService(sources.require(actorA, tenantA, "project"), new TenantBoundaryGuard(), registry, membership);
        var accessB = new JdbcProjectAccessService(sources.require(actorB, tenantB, "project"), new TenantBoundaryGuard(), registry, membership);
        var workA = new JdbcWorkItemService(sources.require(actorA, tenantA, "work-item"), accessA);
        var workB = new JdbcWorkItemService(sources.require(actorB, tenantB, "work-item"), accessB);
        assertThrows(TenantAccessDeniedException.class, () -> sources.require(actorA, tenantB, "work-item"));
        var createdA = workA.create(actorA, new CreateWorkItemCommand(projectA, "A tenant task"));
        workB.create(actorB, new CreateWorkItemCommand(projectB, "B tenant task"));
        assertEquals("A tenant task", workA.list(actorA, projectA).getFirst().title());
        assertEquals("B tenant task", workB.list(actorB, projectB).getFirst().title());
        assertThrows(TenantAccessDeniedException.class, () -> workA.list(actorA, projectB));
        assertThrows(TenantAccessDeniedException.class, () -> workB.list(actorB, projectA));
        assertThrows(ProjectAccessDeniedException.class,
                () -> workA.list(new TrustedRequestContext(bob, tenantA, "impersonated-tenant"), projectA));
        var workOnlySources = TenantModuleDataSources.withVerifiedMySqlIdentities(Map.of(
                new TenantModuleDataSources.Key(tenantA, "work-item"), workDsA,
                new TenantModuleDataSources.Key(tenantB, "work-item"), workDsB));
        var routed = new TenantScopedWorkItemQueryService(workOnlySources, routedAccess);
        var requirements = new TenantScopedRequirementService(sources, routedAccess);
        var requirementId = java.util.UUID.randomUUID();
        requirements.create(actorA, requirementId, projectA, "A requirement", "");
        requirements.create(actorB, requirementId, projectB, "B requirement", "");
        assertEquals("A requirement", requirements.getVersion(actorA, projectA, requirementId, 1).title());
        assertEquals("B requirement", requirements.getVersion(actorB, projectB, requirementId, 1).title());
        assertThrows(TenantAccessDeniedException.class, () -> requirements.getCurrent(actorA, projectB, requirementId));
        var excel=new TenantScopedRequirementExcelImport(sources,routedAccess);
        var row=new com.yunect.devflow.requirement.internal.RequirementExcelTemplate.Row();row.title="A imported requirement";row.description="scoped";
        var bytes=new java.io.ByteArrayOutputStream();
        new org.yunect.foundation.excel.ExcelCodec(new org.yunect.foundation.excel.ExcelSecurityPolicy(500,2,2*1024*1024,32767),org.yunect.foundation.excel.importing.ImportUniqueKeyResolver.none()).writeXlsx(java.util.List.of(row),com.yunect.devflow.requirement.internal.RequirementExcelTemplate.Row.class,bytes);
        var batch=excel.createPreview(actorA,projectA,"requirements.xlsx",new java.io.ByteArrayInputStream(bytes.toByteArray()));
        assertEquals("PREVIEW",excel.getPreview(actorA,projectA,batch).state());
        assertThrows(TenantAccessDeniedException.class,()->excel.getPreview(actorA,projectB,batch));
        assertThrows(IllegalArgumentException.class,()->excel.getPreview(actorB,projectB,batch));
        var request=java.util.UUID.randomUUID();var imported=excel.confirm(actorA,projectA,batch,request);
        assertEquals("COMMITTED",imported.state());assertEquals(imported,excel.confirm(actorA,projectA,batch,request));
        assertEquals("A imported requirement",requirements.getCurrent(actorA,projectA,imported.items().getFirst().id()).title());
        assertThrows(RuntimeException.class,()->requirements.getCurrent(actorB,projectB,imported.items().getFirst().id()));
        var expiredA=excel.createPreview(actorA,projectA,"requirements.xlsx",new java.io.ByteArrayInputStream(bytes.toByteArray()));
        var expiredB=excel.createPreview(actorB,projectB,"requirements.xlsx",new java.io.ByteArrayInputStream(bytes.toByteArray()));
        new org.springframework.jdbc.core.JdbcTemplate(reqDsA).update("UPDATE requirement_excel_batches SET expires_at=DATE_SUB(UTC_TIMESTAMP(6), INTERVAL 1 MINUTE) WHERE id=?",expiredA.toString());
        new org.springframework.jdbc.core.JdbcTemplate(reqDsB).update("UPDATE requirement_excel_batches SET expires_at=DATE_SUB(UTC_TIMESTAMP(6), INTERVAL 1 MINUTE) WHERE id=?",expiredB.toString());
        new TenantRequirementExcelExpiryConfiguration(sources,routedAccess).cleanup();
        assertThrows(IllegalArgumentException.class,()->excel.getPreview(actorA,projectA,expiredA));
        assertThrows(IllegalArgumentException.class,()->excel.getPreview(actorB,projectB,expiredB));
        assertEquals("COMMITTED",excel.getPreview(actorA,projectA,batch).state());
        assertEquals(0,new org.springframework.jdbc.core.JdbcTemplate(reqDsA).queryForObject("SELECT COUNT(*) FROM requirement_excel_rows WHERE batch_id=?",Integer.class,expiredA.toString()));
        assertEquals(0,new org.springframework.jdbc.core.JdbcTemplate(reqDsB).queryForObject("SELECT COUNT(*) FROM requirement_excel_rows WHERE batch_id=?",Integer.class,expiredB.toString()));
        var requirementTree = new TenantScopedRequirementHierarchy(sources, routedAccess, requirements);
        var childId = java.util.UUID.randomUUID();
        var requirementChildRequest = java.util.UUID.randomUUID();
        requirementTree.createChild(actorA, projectA, requirementId, 1, childId, requirementChildRequest, "A child", "A description");
        requirementTree.createChild(actorB, projectB, requirementId, 1, childId, requirementChildRequest, "B child", "B description");
        assertEquals("A child", requirementTree.children(actorA, projectA, requirementId, null, 10).items().getFirst().title());
        assertEquals("B child", requirementTree.children(actorB, projectB, requirementId, null, 10).items().getFirst().title());
        assertEquals("A child", requirementTree.createChild(actorA, projectA, requirementId, 1, childId, requirementChildRequest, "A child", "A description").title());
        assertThrows(TenantAccessDeniedException.class, () -> requirementTree.children(actorA, projectB, requirementId, null, 10));
        var baselineSources=TenantModuleDataSources.withVerifiedMySqlIdentities(Map.of(
                new TenantModuleDataSources.Key(tenantA,"baseline"),source("realabase","realabase"),
                new TenantModuleDataSources.Key(tenantB,"baseline"),source("realbbase","realbbase")));
        var baselines=new TenantScopedProjectBaseline(baselineSources,routedAccess);
        var changeService=new TenantScopedRequirementChanges(sources,routedAccess,requirements);
        var sameBaseline=java.util.UUID.randomUUID();
        baselines.create(actorA,projectA,sameBaseline,new java.math.BigDecimal("100.00"),"OA-A","");
        baselines.create(actorB,projectB,sameBaseline,new java.math.BigDecimal("200.00"),"OA-B","");
        var sameChange=java.util.UUID.randomUUID();
        changeService.create(actorA,projectA,requirementId,sameChange,1,"A scope","OA-A",new java.math.BigDecimal("10.00"));
        changeService.create(actorB,projectB,requirementId,sameChange,1,"B scope","OA-B",new java.math.BigDecimal("20.00"));
        var startedChange=changeService.start(actorA,projectA,sameChange);
        var adjustment=baselines.recordConfirmedChange(actorA,projectA,sameChange,startedChange.deltaPersonDays(),startedChange.approvalReference(),startedChange.description());
        assertEquals(adjustment,baselines.recordConfirmedChange(actorA,projectA,sameChange,startedChange.deltaPersonDays(),startedChange.approvalReference(),startedChange.description()));
        changeService.markPosted(actorA,projectA,sameChange);
        assertEquals("COMPLETED",changeService.complete(actorA,projectA,sameChange,java.util.UUID.randomUUID(),"completed").status());
        assertEquals(0,new java.math.BigDecimal("110.00").compareTo(baselines.ledger(actorA,projectA,null,10).currentPersonDays()));
        assertEquals(0,new java.math.BigDecimal("200.00").compareTo(baselines.ledger(actorB,projectB,null,10).currentPersonDays()));
        assertEquals("PENDING",changeService.get(actorB,projectB,sameChange).status());
        assertThrows(TenantAccessDeniedException.class,()->baselines.get(actorA,projectB));
        var contextFactory=org.mockito.Mockito.mock(ProjectContextFactory.class);
        var baselineAuth=org.mockito.Mockito.mock(org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken.class);
        org.mockito.Mockito.when(contextFactory.forProject(baselineAuth,projectA)).thenReturn(actorA);
        var excessiveChange=java.util.UUID.randomUUID();
        changeService.create(actorA,projectA,requirementId,excessiveChange,1,"excessive reduction","OA-REDUCE",new java.math.BigDecimal("-111.00"));
        var guardedController=new RequirementChangeController(contextFactory,changeService,baselines,routedAccess);
        assertThrows(com.yunect.devflow.baseline.api.ProjectBaselineConflictException.class,()->guardedController.start(baselineAuth,tenantA.value(),projectA.localId(),requirementId,excessiveChange));
        assertEquals("PENDING",changeService.get(actorA,projectA,excessiveChange).status());
        assertEquals("CANCELLED",changeService.cancel(actorA,projectA,excessiveChange,java.util.UUID.randomUUID(),"revised scope").status());
        assertEquals(0,new java.math.BigDecimal("110.00").compareTo(baselines.ledger(actorA,projectA,null,10).currentPersonDays()));
        var uncertainBaseline=org.mockito.Mockito.mock(com.yunect.devflow.baseline.api.ProjectBaselinePort.class,org.mockito.AdditionalAnswers.delegatesTo(baselines));
        var firstBaselineResponse=new AtomicBoolean(true);
        org.mockito.Mockito.doAnswer(invocation->{
            var result=baselines.recordConfirmedChange(invocation.getArgument(0),invocation.getArgument(1),invocation.getArgument(2),invocation.getArgument(3),invocation.getArgument(4),invocation.getArgument(5));
            if(firstBaselineResponse.getAndSet(false))throw new IllegalStateException("simulated lost baseline response");
            return result;
        }).when(uncertainBaseline).recordConfirmedChange(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
        var lostBaselineChange=java.util.UUID.randomUUID();
        changeService.create(actorA,projectA,requirementId,lostBaselineChange,1,"lost baseline response","OA-LOST",new java.math.BigDecimal("5.00"));
        var recoveryController=new RequirementChangeController(contextFactory,changeService,uncertainBaseline,routedAccess);
        assertThrows(IllegalStateException.class,()->recoveryController.start(baselineAuth,tenantA.value(),projectA.localId(),requirementId,lostBaselineChange));
        assertFalse(changeService.get(actorA,projectA,lostBaselineChange).baselinePosted());
        assertTrue(recoveryController.start(baselineAuth,tenantA.value(),projectA.localId(),requirementId,lostBaselineChange).result().baselinePosted());
        assertEquals(0,new java.math.BigDecimal("115.00").compareTo(baselines.ledger(actorA,projectA,null,10).currentPersonDays()));
        assertEquals(2,baselines.ledger(actorA,projectA,null,10).adjustments().size());
        var uncertainChanges=org.mockito.Mockito.mock(com.yunect.devflow.requirement.api.RequirementChangePort.class,org.mockito.AdditionalAnswers.delegatesTo(changeService));
        var firstPostedResponse=new AtomicBoolean(true);
        org.mockito.Mockito.doAnswer(invocation->{
            var result=changeService.markPosted(invocation.getArgument(0),invocation.getArgument(1),invocation.getArgument(2));
            if(firstPostedResponse.getAndSet(false))throw new IllegalStateException("simulated lost posted response");
            return result;
        }).when(uncertainChanges).markPosted(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
        var lostPostedChange=java.util.UUID.randomUUID();
        changeService.create(actorA,projectA,requirementId,lostPostedChange,1,"lost posted response","OA-POSTED",new java.math.BigDecimal("7.00"));
        var postedRecoveryController=new RequirementChangeController(contextFactory,uncertainChanges,baselines,routedAccess);
        assertThrows(IllegalStateException.class,()->postedRecoveryController.start(baselineAuth,tenantA.value(),projectA.localId(),requirementId,lostPostedChange));
        assertTrue(changeService.get(actorA,projectA,lostPostedChange).baselinePosted());
        assertTrue(postedRecoveryController.start(baselineAuth,tenantA.value(),projectA.localId(),requirementId,lostPostedChange).result().baselinePosted());
        assertEquals(0,new java.math.BigDecimal("122.00").compareTo(baselines.ledger(actorA,projectA,null,10).currentPersonDays()));
        assertEquals(3,baselines.ledger(actorA,projectA,null,10).adjustments().size());
        assertEquals(0,new java.math.BigDecimal("200.00").compareTo(baselines.ledger(actorB,projectB,null,10).currentPersonDays()));
        var targetVersionId=java.util.UUID.randomUUID();
        versions.create(actorA,projectA,targetVersionId,"A target",null);
        versions.create(actorB,projectB,targetVersionId,"B target",null);
        var requirementVersions=new TenantScopedRequirementTargetVersionService(sources,routedAccess,requirements,versions);
        var targetRequest=java.util.UUID.randomUUID();
        var targetLink=requirementVersions.change(actorA,projectA,requirementId,1,0,targetRequest,targetVersionId,1L);
        assertEquals(targetLink,requirementVersions.change(actorA,projectA,requirementId,1,0,targetRequest,targetVersionId,1L));
        assertEquals(targetVersionId,requirementVersions.get(actorA,projectA,requirementId).targetId());
        assertNull(requirementVersions.get(actorB,projectB,requirementId).targetId());
        assertEquals(1,requirementVersions.references(actorA,projectA,targetVersionId,null,10).items().size());
        assertTrue(requirementVersions.references(actorB,projectB,targetVersionId,null,10).items().isEmpty());
        assertThrows(TenantAccessDeniedException.class,()->requirementVersions.get(actorA,projectB,requirementId));
        aliceActive.set(false);
        assertThrows(ProjectAccessDeniedException.class,()->requirementVersions.get(actorA,projectA,requirementId));
        aliceActive.set(true);
        var requirementMilestones=new TenantScopedRequirementMilestoneService(sources,routedAccess,requirements,milestones);
        var routedRequirementMilestoneRequest=java.util.UUID.randomUUID();
        var routedRequirementMilestoneLink=requirementMilestones.change(actorA,projectA,requirementId,1,0,routedRequirementMilestoneRequest,routedMilestoneId,1L);
        assertEquals(routedRequirementMilestoneLink,requirementMilestones.change(actorA,projectA,requirementId,1,0,routedRequirementMilestoneRequest,routedMilestoneId,1L));
        assertNull(requirementMilestones.get(actorB,projectB,requirementId).targetId());
        assertEquals(1,requirementMilestones.references(actorA,projectA,routedMilestoneId,null,10).items().size());
        assertTrue(requirementMilestones.references(actorB,projectB,routedMilestoneId,null,10).items().isEmpty());
        aliceActive.set(false);
        assertThrows(ProjectAccessDeniedException.class,()->requirementMilestones.get(actorA,projectA,requirementId));
        aliceActive.set(true);
        var requirementIterations = new TenantScopedRequirementIterationService(sources, routedAccess, requirements, iterations);
        var linkRequest = java.util.UUID.randomUUID();
        var linked = requirementIterations.change(actorA, projectA, requirementId, 1, 0, linkRequest, routedIterationId, 2L);
        assertEquals(linked, requirementIterations.change(actorA, projectA, requirementId, 1, 0, linkRequest, routedIterationId, 2L));
        assertEquals(routedIterationId, requirementIterations.get(actorA, projectA, requirementId).targetId());
        assertNull(requirementIterations.get(actorB, projectB, requirementId).targetId());
        assertEquals(1, requirementIterations.references(actorA, projectA, routedIterationId, null, 10).items().size());
        assertTrue(requirementIterations.references(actorB, projectB, routedIterationId, null, 10).items().isEmpty());
        assertThrows(TenantAccessDeniedException.class, () -> requirementIterations.get(actorA, projectB, requirementId));
        aliceActive.set(false);
        assertThrows(ProjectAccessDeniedException.class, () -> requirementIterations.get(actorA, projectA, requirementId));
        aliceActive.set(true);
        var racingIteration = java.util.UUID.randomUUID();
        iterations.create(actorA, projectA, racingIteration, "Concurrent sprint", start, end);
        var racingRequirement = java.util.UUID.randomUUID();
        requirements.create(actorA, racingRequirement, projectA, "Concurrent requirement", "");
        var concurrentPool = java.util.concurrent.Executors.newSingleThreadExecutor();
        try (var projectConnection = projectDsA.getConnection()) {
            projectConnection.setAutoCommit(false);
            try (var update = projectConnection.prepareStatement("UPDATE project_iterations SET status='CANCELLED',revision=2 WHERE id=?")) {
                update.setString(1, racingIteration.toString());
                assertEquals(1, update.executeUpdate());
            }
            var started = new java.util.concurrent.CountDownLatch(1);
            var concurrentLink = concurrentPool.submit(() -> {
                started.countDown();
                return requirementIterations.change(actorA, projectA, racingRequirement, 1, 0, java.util.UUID.randomUUID(), racingIteration, 1L);
            });
            assertTrue(started.await(5, java.util.concurrent.TimeUnit.SECONDS));
            assertThrows(java.util.concurrent.TimeoutException.class, () -> concurrentLink.get(1, java.util.concurrent.TimeUnit.SECONDS));
            projectConnection.commit();
            var conflict = assertThrows(java.util.concurrent.ExecutionException.class, () -> concurrentLink.get(10, java.util.concurrent.TimeUnit.SECONDS));
            assertInstanceOf(com.yunect.devflow.requirement.internal.RequirementConflictException.class, conflict.getCause());
            assertNull(requirementIterations.get(actorA, projectA, racingRequirement).targetId());
        } finally {
            concurrentPool.shutdownNow();
        }
        var rollbackIteration = java.util.UUID.randomUUID();
        iterations.create(actorA, projectA, rollbackIteration, "Rollback sprint", start, end);
        var rollbackPool = java.util.concurrent.Executors.newSingleThreadExecutor();
        try (var projectConnection = projectDsA.getConnection()) {
            projectConnection.setAutoCommit(false);
            try (var update = projectConnection.prepareStatement("UPDATE project_iterations SET status='CANCELLED',revision=2 WHERE id=?")) {
                update.setString(1, rollbackIteration.toString());
                assertEquals(1, update.executeUpdate());
            }
            var started = new java.util.concurrent.CountDownLatch(1);
            var concurrentLink = rollbackPool.submit(() -> {
                started.countDown();
                return requirementIterations.change(actorA, projectA, racingRequirement, 1, 0, java.util.UUID.randomUUID(), rollbackIteration, 1L);
            });
            assertTrue(started.await(5, java.util.concurrent.TimeUnit.SECONDS));
            assertThrows(java.util.concurrent.TimeoutException.class, () -> concurrentLink.get(1, java.util.concurrent.TimeUnit.SECONDS));
            projectConnection.rollback();
            assertEquals(rollbackIteration, concurrentLink.get(10, java.util.concurrent.TimeUnit.SECONDS).targetId());
        } finally {
            rollbackPool.shutdownNow();
        }
        var lifecycle = new TenantScopedRequirementLifecycle(sources, routedAccess, requirements);
        var lifecycleRequest = java.util.UUID.randomUUID();
        assertEquals("IN_PROGRESS", lifecycle.change(actorA, projectA, requirementId, 1, 0, lifecycleRequest, "IN_PROGRESS", "").status());
        assertEquals("IN_PROGRESS", lifecycle.change(actorA, projectA, requirementId, 1, 0, lifecycleRequest, "IN_PROGRESS", "").status());
        assertEquals("PLANNED", lifecycle.get(actorB, projectB, requirementId).status());
        assertTrue(lifecycle.history(actorB, projectB, requirementId, null, 10).items().isEmpty());
        assertEquals(1, lifecycle.history(actorA, projectA, requirementId, null, 10).items().size());
        assertThrows(TenantAccessDeniedException.class, () -> lifecycle.get(actorA, projectB, requirementId));
        var criteria = new TenantScopedRequirementCriteria(sources, routedAccess, requirements);
        var criteriaId = java.util.UUID.randomUUID();
        requirements.create(actorA, criteriaId, projectA, "A criteria requirement", "");
        requirements.create(actorB, criteriaId, projectB, "B criteria requirement", "");
        var criteriaRequest = java.util.UUID.randomUUID();
        assertEquals("A acceptance", criteria.change(actorA, projectA, criteriaId, 1, criteriaRequest, "A acceptance").criteria());
        assertEquals(2, criteria.change(actorA, projectA, criteriaId, 1, criteriaRequest, "A acceptance").version());
        assertEquals("", criteria.get(actorB, projectB, criteriaId, 1).criteria());
        assertTrue(criteria.history(actorB, projectB, criteriaId, null, 10).items().isEmpty());
        assertEquals(1, criteria.history(actorA, projectA, criteriaId, null, 10).items().size());
        assertThrows(TenantAccessDeniedException.class, () -> criteria.get(actorA, projectB, criteriaId, 1));
        var acceptanceEligibility = new TenantScopedProjectSubjectEligibility(sources,registry,membership,ds -> new JdbcProjectGuestEligibility(ds,registry,membership));
        var acceptance = new TenantScopedRequirementAcceptanceOwners(sources,routedAccess,requirements,acceptanceEligibility);
        var acceptanceId = java.util.UUID.randomUUID();
        requirements.create(actorA,acceptanceId,projectA,"A acceptance","");
        requirements.create(actorB,acceptanceId,projectB,"B acceptance","");
        acceptance.change(actorA,projectA,acceptanceId,1,0,java.util.UUID.randomUUID(),alice);
        acceptance.change(actorB,projectB,acceptanceId,1,0,java.util.UUID.randomUUID(),bob);
        lifecycle.change(actorA,projectA,acceptanceId,1,0,java.util.UUID.randomUUID(),"IN_PROGRESS","");
        lifecycle.change(actorA,projectA,acceptanceId,1,1,java.util.UUID.randomUUID(),"READY_FOR_ACCEPTANCE","");
        assertEquals("A acceptance",acceptance.mineOne(actorA,projectA,acceptanceId).title());
        assertTrue(acceptance.mine(actorB,projectB,null,20).items().isEmpty());
        assertTrue(acceptance.get(actorA,projectA,acceptanceId).eligible());
        assertThrows(TenantAccessDeniedException.class,()->acceptance.mine(actorA,projectB,null,20));
        aliceActive.set(false);
        assertThrows(ProjectAccessDeniedException.class,()->acceptance.mine(actorA,projectA,null,20));
        aliceActive.set(true);
        var handoffEligibility=new TenantScopedProjectSubjectEligibility(sources,registry,membership,ds->new JdbcProjectGuestEligibility(ds,registry,membership));
        var commands = new TenantScopedWorkItemCommandService(workOnlySources, routedAccess, handoffEligibility,
                (actor, project, id, version) -> requirements.getVersion(actor, project, id, version));
        // 交接控制器使用真实的分库路由和受限账号，跨产品请求仅以替身提供授权结果。
        var handoffProject=new ProjectRef(tenantA,"handoff-project");
        for(var action:List.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM,ProjectAction.MANAGE_PROJECT))
            new JdbcTemplate(projectDsA).update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenantA.value(),handoffProject.localId(),alice.issuer(),alice.subject(),action.name());
        var handoffContexts=org.mockito.Mockito.mock(ProjectContextFactory.class);
        var client=org.mockito.Mockito.mock(MsgFlowDiscussionClient.class);
        var auth=org.mockito.Mockito.mock(org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken.class);
        org.mockito.Mockito.when(handoffContexts.forProject(auth,handoffProject)).thenReturn(actorA);
        org.mockito.Mockito.when(handoffContexts.forProject(auth,projectB)).thenReturn(actorA);
        var grant=java.util.UUID.randomUUID();var secret="grant1-"+java.util.UUID.randomUUID();var handoffId=java.util.UUID.randomUUID();
        var original=new MsgFlowDiscussionClient.Source("room",List.of("message"));
        org.mockito.Mockito.when(client.read(grant,secret)).thenReturn(Optional.of(new MsgFlowDiscussionClient.Draft(original,List.of("discussion"),"discussion")));
        org.mockito.Mockito.when(client.complete(grant,secret,tenantA.value(),handoffProject.localId(),handoffId)).thenReturn(true);
        org.mockito.Mockito.when(client.source(tenantA.value(),handoffProject.localId(),handoffId)).thenReturn(Optional.of(original));
        var handoff=new MsgFlowDiscussionController(handoffContexts,routedAccess,client,commands,routed,commands);
        var handoffInput=new MsgFlowDiscussionController.Confirm(grant,secret,handoffId,"交接工作项",com.yunect.devflow.workitem.api.WorkItemType.TASK,"讨论结论");
        assertEquals(org.springframework.http.HttpStatus.FORBIDDEN,handoff.confirm(auth,tenantB.value(),projectB.localId(),handoffInput).getStatusCode());
        org.mockito.Mockito.verify(client,org.mockito.Mockito.never()).read(grant,secret);
        assertEquals("LINKED",handoff.confirm(auth,tenantA.value(),handoffProject.localId(),handoffInput).getBody().state());
        assertEquals("LINKED",handoff.confirm(auth,tenantA.value(),handoffProject.localId(),handoffInput).getBody().state());
        assertEquals("交接工作项",routed.get(actorA,handoffProject,new WorkItemId(handoffId)).title());
        assertEquals("讨论结论",commands.details(actorA,handoffProject,new WorkItemId(handoffId)).details().description());
        assertEquals(1,routed.list(actorA,handoffProject).size());
        new org.springframework.boot.test.context.runner.ApplicationContextRunner()
                .withUserConfiguration(TenantModuleCoreRoutingConfiguration.class)
                .withPropertyValues("devflow.data-isolation.mode=tenant-module")
                .withBean(TenantModuleDataSources.class, () -> sources)
                .withBean(TenantRegistryPort.class, () -> registry)
                .withBean(TenantMembershipPort.class, () -> membership)
                .withBean(TenantAdministrationPort.class, () -> tenantAdmin)
                .run(context -> {
                    assertNull(context.getStartupFailure());
                    var items=context.getBean(com.yunect.devflow.workitem.api.IdempotentWorkItemCommandService.class);
                    var queries=context.getBean(com.yunect.devflow.workitem.api.WorkItemQueryService.class);
                    var details=context.getBean(com.yunect.devflow.workitem.api.WorkItemDetailsService.class);
                    var rules=context.getBean(com.yunect.devflow.workitem.api.WorkItemWorkflowPort.class);
                    var handoffs=context.getBean(com.yunect.devflow.workitem.api.WorkItemReturnPort.class);
                    var receipts=context.getBean(com.yunect.devflow.workitem.api.WorkItemAcknowledgementPort.class);
                    var iteration=context.getBean(ProjectIterationService.class);
                    var milestone=context.getBean(ProjectMilestoneService.class);
                    var version=context.getBean(ProjectReleaseVersionService.class);
                    var projectTree=context.getBean(ProjectHierarchyPort.class);
                    var projectInvitations=context.getBean(ProjectInvitationPort.class);
                    var milestoneVersions=context.getBean(MilestoneVersionPort.class);
                    var iterationLink=context.getBean(com.yunect.devflow.workitem.api.WorkItemIterationPort.class);
                    var milestoneLink=context.getBean(com.yunect.devflow.workitem.api.WorkItemMilestonePort.class);
                    var versionLink=context.getBean(com.yunect.devflow.workitem.api.WorkItemTargetVersionPort.class);
                    var hierarchy=context.getBean(com.yunect.devflow.workitem.api.WorkItemHierarchyPort.class);
                    var dependencies=context.getBean(com.yunect.devflow.workitem.api.WorkItemDependencyPort.class);
                    var id=new WorkItemId(java.util.UUID.randomUUID());
                    items.create(actorA,id,new CreateWorkItemCommand(handoffProject,"Spring 分库交接"));
                    details.updateDetails(actorA,handoffProject,id,1,new com.yunect.devflow.workitem.api.WorkItemDetails("保留讨论上下文","","",""));
                    assertEquals("Spring 分库交接",queries.get(actorA,handoffProject,id).title());
                    assertEquals("保留讨论上下文",details.details(actorA,handoffProject,id).details().description());
                    assertNotNull(rules.get(actorA,handoffProject,com.yunect.devflow.workitem.api.WorkItemType.TASK));
                    assertTrue(handoffs.history(actorA,handoffProject,id,null,10).items().isEmpty());
                    assertTrue(receipts.history(actorA,handoffProject,id,null,10).items().isEmpty());
                    var iterationId=java.util.UUID.randomUUID();var milestoneId=java.util.UUID.randomUUID();var versionId=java.util.UUID.randomUUID();
                    var date=java.time.LocalDate.of(2026,12,31);
                    iteration.create(actorA,handoffProject,iterationId,"交接迭代",date,date);
                    milestone.create(actorA,handoffProject,milestoneId,"交接里程碑",date);
                    version.create(actorA,handoffProject,versionId,"交接版本",date);
                    milestone.create(actorB,projectB,milestoneId,"另一租户里程碑",date);
                    version.create(actorB,projectB,versionId,"另一租户版本",date);
                    var milestoneVersionRequest=java.util.UUID.randomUUID();
                    assertEquals(versionId,milestoneVersions.change(actorA,handoffProject,milestoneId,0,milestoneVersionRequest,versionId).versionId());
                    assertEquals(versionId,milestoneVersions.change(actorA,handoffProject,milestoneId,0,milestoneVersionRequest,versionId).versionId());
                    assertNull(milestoneVersions.get(actorB,projectB,milestoneId).versionId());
                    assertEquals(1,milestoneVersions.history(actorA,handoffProject,milestoneId).size());
                    assertEquals(directoryA,projectTree.setParent(actorA,directoryA2,directoryA,0,java.util.UUID.randomUUID()).parent());
                    assertTrue(projectTree.within(actorA,directoryA,directoryA2));
                    assertThrows(TenantAccessDeniedException.class,()->projectTree.parent(actorA,directoryB));
                    assertFalse(projectInvitations.incomingPage(actorB,tenantB,null,10).items().isEmpty());
                    assertEquals(iterationId,iterationLink.change(actorA,handoffProject,id,queries.get(actorA,handoffProject,id).version(),0,java.util.UUID.randomUUID(),iterationId,1L).targetId());
                    assertEquals(milestoneId,milestoneLink.change(actorA,handoffProject,id,queries.get(actorA,handoffProject,id).version(),0,java.util.UUID.randomUUID(),milestoneId,1L).targetId());
                    assertEquals(versionId,versionLink.change(actorA,handoffProject,id,queries.get(actorA,handoffProject,id).version(),0,java.util.UUID.randomUUID(),versionId,1L).targetId());
                    assertTrue(hierarchy.roots(actorA,handoffProject,null,10).items().stream().anyMatch(item->item.id().equals(id)));
                    assertTrue(dependencies.list(actorA,handoffProject,id,true,null,10).items().isEmpty());
                    assertThrows(TenantAccessDeniedException.class,()->queries.get(actorA,projectB,id));
                    assertThrows(TenantAccessDeniedException.class,()->rules.get(actorA,projectB,com.yunect.devflow.workitem.api.WorkItemType.TASK));
                    assertThrows(TenantAccessDeniedException.class,()->handoffs.history(actorA,projectB,id,null,10));
                    assertThrows(TenantAccessDeniedException.class,()->receipts.history(actorA,projectB,id,null,10));
                    assertThrows(TenantAccessDeniedException.class,()->iterationLink.get(actorA,projectB,id));
                    assertThrows(TenantAccessDeniedException.class,()->milestoneLink.get(actorA,projectB,id));
                    assertThrows(TenantAccessDeniedException.class,()->versionLink.get(actorA,projectB,id));
                    assertThrows(TenantAccessDeniedException.class,()->milestoneVersions.get(actorA,projectB,milestoneId));
                    aliceActive.set(false);
                    assertThrows(ProjectAccessDeniedException.class,()->queries.get(actorA,handoffProject,id));
                    assertThrows(ProjectAccessDeniedException.class,()->rules.get(actorA,handoffProject,com.yunect.devflow.workitem.api.WorkItemType.TASK));
                    assertThrows(ProjectAccessDeniedException.class,()->handoffs.history(actorA,handoffProject,id,null,10));
                    assertThrows(ProjectAccessDeniedException.class,()->receipts.history(actorA,handoffProject,id,null,10));
                    assertThrows(ProjectAccessDeniedException.class,()->iterationLink.get(actorA,handoffProject,id));
                    assertThrows(ProjectAccessDeniedException.class,()->milestoneLink.get(actorA,handoffProject,id));
                    assertThrows(ProjectAccessDeniedException.class,()->versionLink.get(actorA,handoffProject,id));
                    assertThrows(ProjectAccessDeniedException.class,()->milestoneVersions.get(actorA,handoffProject,milestoneId));
                    aliceActive.set(true);
                });
        var resourceProperties = new java.util.ArrayList<String>(List.of(
                "devflow.data-isolation.mode=tenant-module", "devflow.data-isolation.max-connections=4"));
        var resourceData = List.of(new String[]{"tenant-a","project","realaproj"},
                new String[]{"tenant-a","work-item","realawork"},
                new String[]{"tenant-b","project","realbproj"},
                new String[]{"tenant-b","work-item","realbwork"});
        for (int i=0; i<resourceData.size(); i++) {
            var entry=resourceData.get(i);var prefix="devflow.data-isolation.resources["+i+"].";
            resourceProperties.add(prefix+"tenant="+entry[0]);resourceProperties.add(prefix+"module="+entry[1]);
            resourceProperties.add(prefix+"url="+source(entry[2],entry[2]).getUrl());
            resourceProperties.add(prefix+"username="+entry[2]);resourceProperties.add(prefix+"password="+PASSWORD);
            resourceProperties.add(prefix+"max-pool-size=1");
        }
        var closedPool=new java.util.concurrent.atomic.AtomicReference<javax.sql.DataSource>();
        try(var c=DriverManager.getConnection(MYSQL.getJdbcUrl(),"root",PASSWORD);var sql=c.createStatement()){
            sql.execute("CREATE DATABASE `pocvalidation`");
            sql.execute("CREATE TABLE `pocvalidation`.tenant_registry (tenant_id VARCHAR(255) NOT NULL,status VARCHAR(32) NOT NULL)");
            sql.execute("INSERT INTO `pocvalidation`.tenant_registry VALUES ('tenant-a','ACTIVE'),('tenant-b','ACTIVE')");
        }
        new org.springframework.boot.test.context.runner.ApplicationContextRunner()
                .withUserConfiguration(TenantModuleCoreRoutingConfiguration.class)
                .withPropertyValues(resourceProperties.toArray(String[]::new))
                .withBean(javax.sql.DataSource.class, () -> source("pocvalidation","root"))
                .withBean(TenantRegistryPort.class, () -> registry)
                .withBean(TenantMembershipPort.class, () -> membership)
                .withBean(TenantAdministrationPort.class, () -> tenantAdmin)
                .run(context -> {
                    assertNull(context.getStartupFailure());
                    var actual=context.getBean(TenantModuleDataSources.class);
                    closedPool.set(actual.require(actorA,tenantA,"work-item"));
                    assertNotNull(context.getBean(TenantModuleResourcePools.class));
                    var query=context.getBean(com.yunect.devflow.workitem.api.WorkItemQueryService.class);
                    assertEquals("交接工作项",query.get(actorA,handoffProject,new WorkItemId(handoffId)).title());
                    assertThrows(TenantAccessDeniedException.class,()->query.get(actorA,projectB,new WorkItemId(handoffId)));
                });
        assertThrows(java.sql.SQLException.class, () -> closedPool.get().getConnection());
        org.springframework.beans.factory.ObjectProvider<com.yunect.devflow.requirement.api.RequirementReadPort> requirementProvider=org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class);
        var assembled=new DevFlowCoreConfiguration.WorkItemConfiguration().persistentWorkItemService(workDsA,routedAccess,handoffEligibility,requirementProvider);
        var assembledId=new WorkItemId(java.util.UUID.randomUUID());
        assertEquals(assembledId,assembled.create(actorA,assembledId,new CreateWorkItemCommand(handoffProject,"按模块装配的工作项")).id());
        assertThrows(TenantAccessDeniedException.class,()->assembled.get(actorA,projectB,assembledId));
        var workConfiguration = new DevFlowCoreConfiguration.WorkItemConfiguration();
        var assembledWorkflow = workConfiguration.workItemWorkflow(workDsA, routedAccess);
        var assembledAcknowledgements = workConfiguration.workItemAcknowledgements(workDsA, routedAccess);
        var assembledReturns = workConfiguration.workItemReturns(workDsA, routedAccess, handoffEligibility);
        assertNotNull(assembledWorkflow.get(actorA, handoffProject, com.yunect.devflow.workitem.api.WorkItemType.TASK));
        assertTrue(assembledAcknowledgements.history(actorA, handoffProject, assembledId, null, 10).items().isEmpty());
        assertTrue(assembledReturns.history(actorA, handoffProject, assembledId, null, 10).items().isEmpty());
        assertThrows(TenantAccessDeniedException.class, () -> assembledWorkflow.get(actorA, projectB, com.yunect.devflow.workitem.api.WorkItemType.TASK));
        assertThrows(TenantAccessDeniedException.class, () -> assembledAcknowledgements.history(actorA, projectB, assembledId, null, 10));
        assertThrows(TenantAccessDeniedException.class, () -> assembledReturns.history(actorA, projectB, assembledId, null, 10));
        aliceActive.set(false);
        assertThrows(ProjectAccessDeniedException.class, () -> assembledWorkflow.get(actorA, handoffProject, com.yunect.devflow.workitem.api.WorkItemType.TASK));
        assertThrows(ProjectAccessDeniedException.class, () -> assembledAcknowledgements.history(actorA, handoffProject, assembledId, null, 10));
        assertThrows(ProjectAccessDeniedException.class, () -> assembledReturns.history(actorA, handoffProject, assembledId, null, 10));
        aliceActive.set(true);
        assertEquals(original,handoff.source(auth,tenantA.value(),handoffProject.localId(),handoffId).getBody());
        aliceActive.set(false);
        assertEquals(org.springframework.http.HttpStatus.FORBIDDEN,handoff.source(auth,tenantA.value(),handoffProject.localId(),handoffId).getStatusCode());
        aliceActive.set(true);
        var retryId = new WorkItemId(java.util.UUID.randomUUID());
        var commandA = new CreateWorkItemCommand(projectA, "Idempotent tenant A task");
        assertEquals(retryId, commands.create(actorA, retryId, commandA).id());
        assertEquals(retryId, commands.create(actorA, retryId, commandA).id());
        assertEquals(retryId, commands.create(actorB, retryId, new CreateWorkItemCommand(projectB, "Same ID tenant B task")).id());
        var time=new TenantScopedTimeEntryService(sources,routedAccess,routed);
        var entryId=java.util.UUID.randomUUID();var day=java.time.LocalDate.of(2026,12,1);
        var entryA=new com.yunect.devflow.time.api.TimeEntryCommand(entryId,retryId,day,new java.math.BigDecimal("2"),"开发","A work");
        var entryB=new com.yunect.devflow.time.api.TimeEntryCommand(entryId,retryId,day,new java.math.BigDecimal("3"),"测试","B work");
        assertEquals(entryA.id(),time.record(actorA,projectA,entryA).id());assertEquals(entryB.id(),time.record(actorB,projectB,entryB).id());
        var totalFilter=new com.yunect.devflow.time.api.TimeEntryFilter(null,null,null,null,null,null,true);
        assertEquals(0,new java.math.BigDecimal("2").compareTo(time.totalHours(actorA,projectA,totalFilter)));assertEquals(0,new java.math.BigDecimal("3").compareTo(time.totalHours(actorB,projectB,totalFilter)));assertThrows(TenantAccessDeniedException.class,()->time.totalHours(actorA,projectB,totalFilter));
        assertEquals(0,new java.math.BigDecimal("2").compareTo(time.mine(actorA,projectA).getFirst().hours()));
        var edit=new com.yunect.devflow.time.api.TimeEntryCorrection(day,new java.math.BigDecimal("4"),"开发","corrected","补正");
        assertEquals(2,time.correct(actorA,projectA,entryId,1,edit).version());
        assertEquals(0,new java.math.BigDecimal("4").compareTo(time.totalHours(actorA,projectA,totalFilter)));
        assertEquals(0,new java.math.BigDecimal("3").compareTo(time.mine(actorB,projectB).getFirst().hours()));
        var reviewerActor=new TrustedRequestContext(reviewer,tenantA,"reviewer");
        var projectJdbcForReview=new JdbcTemplate(projectDsA);
        for(var action:List.of(ProjectAction.VIEW,ProjectAction.VIEW_PROJECT_TIME,ProjectAction.MANAGE_PROJECT_TIME))
            projectJdbcForReview.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenantA.value(),projectA.localId(),reviewer.issuer(),reviewer.subject(),action.name());
        var approvals=new TenantScopedTimeApproval(sources,routedAccess);
        assertEquals("SUBMITTED",approvals.transition(actorA,projectA,entryId,alice.issuer(),alice.subject(),2,0,java.util.UUID.randomUUID(),"SUBMIT","").status());
        assertEquals(1,approvals.pending(reviewerActor,projectA,null,10).items().size());
        assertEquals("DRAFT",approvals.get(actorB,projectB,entryId,bob.issuer(),bob.subject()).status());
        assertThrows(ProjectAccessDeniedException.class,()->approvals.transition(actorA,projectA,entryId,alice.issuer(),alice.subject(),2,1,java.util.UUID.randomUUID(),"APPROVE",""));
        assertEquals("APPROVED",approvals.transition(reviewerActor,projectA,entryId,alice.issuer(),alice.subject(),2,1,java.util.UUID.randomUUID(),"APPROVE","").status());
        assertThrows(com.yunect.devflow.time.api.TimeApprovalLockedException.class,()->time.correct(actorA,projectA,entryId,2,edit));
        assertThrows(TenantAccessDeniedException.class,()->approvals.get(actorA,projectB,entryId,bob.issuer(),bob.subject()));
        var activities=new TenantScopedTimeActivityDirectory(sources,routedAccess);
        var activityId=java.util.UUID.randomUUID();
        activities.create(actorA,projectA,activityId,"开发");
        assertEquals(1,activities.setStrict(actorA,projectA,0,true).version());
        assertTrue(activities.policy(actorA,projectA).strict());assertFalse(activities.policy(actorB,projectB).strict());
        assertTrue(activities.list(actorB,projectB).isEmpty());
        var unlistedA=new com.yunect.devflow.time.api.TimeEntryCommand(java.util.UUID.randomUUID(),retryId,day,new java.math.BigDecimal("1"),"未知活动","");
        assertThrows(IllegalArgumentException.class,()->time.record(actorA,projectA,unlistedA));
        assertEquals(unlistedA.id(),time.record(actorB,projectB,unlistedA).id());
        assertThrows(TenantAccessDeniedException.class,()->activities.list(actorA,projectB));
        var periodLocks=new TenantScopedTimePeriodLock(sources,routedAccess);
        assertEquals(1,periodLocks.update(actorA,projectA,0,java.util.UUID.randomUUID(),day,"关账"));
        assertEquals(day,periodLocks.get(actorA,projectA).lockedThrough());assertNull(periodLocks.get(actorB,projectB).lockedThrough());
        var afterLock=new com.yunect.devflow.time.api.TimeEntryCommand(java.util.UUID.randomUUID(),retryId,day,new java.math.BigDecimal("1"),"开发","");
        assertThrows(com.yunect.devflow.time.api.TimePeriodLockedException.class,()->time.record(actorA,projectA,afterLock));
        assertEquals(afterLock.id(),time.record(actorB,projectB,afterLock).id());
        assertEquals(1,periodLocks.history(actorA,projectA,10).size());assertTrue(periodLocks.history(actorB,projectB,10).isEmpty());
        assertThrows(TenantAccessDeniedException.class,()->periodLocks.get(actorA,projectB));
        assertThrows(TenantAccessDeniedException.class,()->time.mine(actorA,projectB));
        aliceActive.set(false);assertThrows(RuntimeException.class,()->time.mine(actorA,projectA));aliceActive.set(true);
        try(var connection=source("realatime","realatime").getConnection();var statement=connection.createStatement()) {
            assertDenied(()->statement.executeQuery("SELECT * FROM realbtime.time_entries"));
            assertDenied(()->statement.executeQuery("SELECT * FROM realawork.work_items"));
        }
        assertEquals("Idempotent tenant A task", routed.get(actorA, projectA, retryId).title());
        assertEquals("Same ID tenant B task", routed.get(actorB, projectB, retryId).title());
        var tree = new TenantScopedWorkItemHierarchyService(workOnlySources, routedAccess, handoffEligibility, routed);
        commands.create(actorB, createdA.id(), new CreateWorkItemCommand(projectB, "B matching parent"));
        var child = new WorkItemId(java.util.UUID.randomUUID());
        var childRequest = java.util.UUID.randomUUID();
        var createdChild = tree.createChild(actorA, projectA, createdA.id(), routed.get(actorA, projectA, createdA.id()).version(), child, childRequest, "A child", com.yunect.devflow.workitem.api.WorkItemType.TASK);
        assertEquals(child, createdChild.id());
        commands.create(actorB, child, new CreateWorkItemCommand(projectB, "B unrelated item"));
        assertEquals(createdA.id().value(), tree.get(actorA, projectA, child).parentId());
        assertNull(tree.get(actorB, projectB, child).parentId());
        assertEquals(1, tree.children(actorA, projectA, createdA.id(), null, 10).items().size());
        assertTrue(tree.children(actorB, projectB, createdA.id(), null, 10).items().isEmpty());
        assertThrows(TenantAccessDeniedException.class, () -> tree.get(actorA, projectB, child));
        var dependencies = new TenantScopedWorkItemDependencyService(workOnlySources, routedAccess, routed);
        var dependencyRequest = java.util.UUID.randomUUID();
        assertTrue(dependencies.change(actorA, projectA, retryId, createdA.id(), dependencyRequest, true));
        assertTrue(dependencies.change(actorA, projectA, retryId, createdA.id(), dependencyRequest, true));
        assertEquals(1, dependencies.list(actorA, projectA, retryId, true, null, 10).items().size());
        assertTrue(dependencies.list(actorB, projectB, retryId, true, null, 10).items().isEmpty());
        assertEquals(1, dependencies.summary(actorA, projectA, List.of(retryId.value())).get(retryId.value()).total());
        assertThrows(TenantAccessDeniedException.class, () -> dependencies.list(actorA, projectB, retryId, true, null, 10));
        var milestoneId = java.util.UUID.randomUUID();
        new com.yunect.devflow.project.internal.JdbcProjectMilestone(projectDsA, accessA)
                .create(actorA, projectA, milestoneId, "A milestone", java.time.LocalDate.of(2026, 12, 31));
        new com.yunect.devflow.project.internal.JdbcProjectMilestone(projectDsB, accessB)
                .create(actorB, projectB, milestoneId, "B milestone", java.time.LocalDate.of(2026, 12, 31));
        var milestoneLinks = new TenantScopedWorkItemMilestoneService(workOnlySources, routedAccess, milestones, routed);
        var milestoneRequest = java.util.UUID.randomUUID();
        var milestoneLink = milestoneLinks.change(actorA, projectA, retryId, routed.get(actorA, projectA, retryId).version(), 0, milestoneRequest, milestoneId, 1L);
        assertEquals("A milestone", milestoneLink.targetName());
        assertEquals(milestoneLink, milestoneLinks.change(actorA, projectA, retryId, routed.get(actorA, projectA, retryId).version(), 0, milestoneRequest, milestoneId, 1L));
        assertNull(milestoneLinks.get(actorB, projectB, retryId).targetId());
        assertEquals(1, milestoneLinks.references(actorA, projectA, milestoneId, null, 10).items().size());
        assertTrue(milestoneLinks.references(actorB, projectB, milestoneId, null, 10).items().isEmpty());
        assertThrows(TenantAccessDeniedException.class, () -> milestoneLinks.get(actorA, projectB, retryId));
        var cancellingMilestone = java.util.UUID.randomUUID();
        new com.yunect.devflow.project.internal.JdbcProjectMilestone(projectDsA, accessA)
                .create(actorA, projectA, cancellingMilestone, "Cancelling", java.time.LocalDate.of(2026, 12, 31));
        var pool = java.util.concurrent.Executors.newSingleThreadExecutor();
        try (var projectConnection = projectDsA.getConnection()) {
            projectConnection.setAutoCommit(false);
            try (var update = projectConnection.prepareStatement("UPDATE project_milestones SET status='CANCELLED',revision=2 WHERE id=?")) {
                update.setString(1, cancellingMilestone.toString());
                assertEquals(1, update.executeUpdate());
            }
            var started = new java.util.concurrent.CountDownLatch(1);
            var linkDuringCancellation = pool.submit(() -> {
                started.countDown();
                return milestoneLinks.change(actorA, projectA, retryId, routed.get(actorA, projectA, retryId).version(), 1, java.util.UUID.randomUUID(), cancellingMilestone, 1L);
            });
            assertTrue(started.await(5, java.util.concurrent.TimeUnit.SECONDS));
            assertThrows(java.util.concurrent.TimeoutException.class, () -> linkDuringCancellation.get(1, java.util.concurrent.TimeUnit.SECONDS));
            projectConnection.commit();
            var conflict = assertThrows(java.util.concurrent.ExecutionException.class, () -> linkDuringCancellation.get(10, java.util.concurrent.TimeUnit.SECONDS));
            assertEquals("WorkItemConflictException", conflict.getCause().getClass().getSimpleName());
            assertEquals(milestoneId, milestoneLinks.get(actorA, projectA, retryId).targetId());
        } finally {
            pool.shutdownNow();
        }
        var versionId = java.util.UUID.randomUUID();
        new com.yunect.devflow.project.internal.JdbcProjectReleaseVersion(projectDsA, accessA)
                .create(actorA, projectA, versionId, "A release", java.time.LocalDate.of(2026, 12, 31));
        new com.yunect.devflow.project.internal.JdbcProjectReleaseVersion(projectDsB, accessB)
                .create(actorB, projectB, versionId, "B release", java.time.LocalDate.of(2026, 12, 31));
        var versionLinks = new TenantScopedWorkItemTargetVersionService(workOnlySources, routedAccess, versions, routed);
        var versionRequest = java.util.UUID.randomUUID();
        var versionLink = versionLinks.change(actorA, projectA, retryId, routed.get(actorA, projectA, retryId).version(), 0, versionRequest, versionId, 1L);
        assertEquals("A release", versionLink.targetName());
        assertEquals(versionLink, versionLinks.change(actorA, projectA, retryId, routed.get(actorA, projectA, retryId).version(), 0, versionRequest, versionId, 1L));
        assertNull(versionLinks.get(actorB, projectB, retryId).targetId());
        assertEquals(1, versionLinks.references(actorA, projectA, versionId, null, 10).items().size());
        assertTrue(versionLinks.references(actorB, projectB, versionId, null, 10).items().isEmpty());
        assertThrows(TenantAccessDeniedException.class, () -> versionLinks.get(actorA, projectB, retryId));
        var iterationId = java.util.UUID.randomUUID();
        new com.yunect.devflow.project.internal.JdbcProjectIteration(projectDsA, accessA)
                .create(actorA, projectA, iterationId, "A sprint", java.time.LocalDate.of(2026, 12, 1), java.time.LocalDate.of(2026, 12, 15));
        new com.yunect.devflow.project.internal.JdbcProjectIteration(projectDsB, accessB)
                .create(actorB, projectB, iterationId, "B sprint", java.time.LocalDate.of(2026, 12, 1), java.time.LocalDate.of(2026, 12, 15));
        var iterationLinks = new TenantScopedWorkItemIterationService(workOnlySources, routedAccess, iterations, routed);
        var iterationRequest = java.util.UUID.randomUUID();
        var iterationLink = iterationLinks.change(actorA, projectA, retryId, routed.get(actorA, projectA, retryId).version(), 0, iterationRequest, iterationId, 1L);
        assertEquals("A sprint", iterationLink.targetName());
        assertEquals(iterationLink, iterationLinks.change(actorA, projectA, retryId, routed.get(actorA, projectA, retryId).version(), 0, iterationRequest, iterationId, 1L));
        assertNull(iterationLinks.get(actorB, projectB, retryId).targetId());
        assertEquals(1, iterationLinks.references(actorA, projectA, iterationId, null, 10).items().size());
        assertTrue(iterationLinks.references(actorB, projectB, iterationId, null, 10).items().isEmpty());
        assertThrows(TenantAccessDeniedException.class, () -> iterationLinks.get(actorA, projectB, retryId));
        var retiringVersion = java.util.UUID.randomUUID();
        new com.yunect.devflow.project.internal.JdbcProjectReleaseVersion(projectDsA, accessA)
                .create(actorA, projectA, retiringVersion, "Retiring release", java.time.LocalDate.of(2026, 12, 31));
        assertConcurrentTargetChange(projectDsA, "UPDATE project_delivery_versions SET status='ARCHIVED',revision=2 WHERE id=?", retiringVersion,
                () -> versionLinks.change(actorA, projectA, retryId, routed.get(actorA, projectA, retryId).version(), 1, java.util.UUID.randomUUID(), retiringVersion, 1L));
        assertEquals(versionId, versionLinks.get(actorA, projectA, retryId).targetId());
        var closingIteration = java.util.UUID.randomUUID();
        new com.yunect.devflow.project.internal.JdbcProjectIteration(projectDsA, accessA)
                .create(actorA, projectA, closingIteration, "Closing sprint", java.time.LocalDate.of(2026, 12, 1), java.time.LocalDate.of(2026, 12, 15));
        assertConcurrentTargetChange(projectDsA, "UPDATE project_iterations SET status='CLOSED',revision=2 WHERE id=?", closingIteration,
                () -> iterationLinks.change(actorA, projectA, retryId, routed.get(actorA, projectA, retryId).version(), 1, java.util.UUID.randomUUID(), closingIteration, 1L));
        assertEquals(iterationId, iterationLinks.get(actorA, projectA, retryId).targetId());
        var workflows = new TenantScopedWorkItemWorkflowService(workOnlySources, routedAccess);
        var defaultRules = workflows.get(actorA, projectA, com.yunect.devflow.workitem.api.WorkItemType.TASK);
        var modifiedRules = new java.util.HashSet<>(defaultRules.edges());
        modifiedRules.remove(new com.yunect.devflow.workitem.api.WorkItemWorkflowPort.Edge(WorkItemStatus.TODO, WorkItemStatus.BLOCKED));
        var workflowRequest = java.util.UUID.randomUUID();
        assertEquals(1, workflows.update(actorA, projectA, com.yunect.devflow.workitem.api.WorkItemType.TASK, 0, workflowRequest, modifiedRules));
        assertEquals(1, workflows.update(actorA, projectA, com.yunect.devflow.workitem.api.WorkItemType.TASK, 0, workflowRequest, modifiedRules));
        assertEquals(0, workflows.get(actorB, projectB, com.yunect.devflow.workitem.api.WorkItemType.TASK).revision());
        assertEquals(1, workflows.history(actorA, projectA, com.yunect.devflow.workitem.api.WorkItemType.TASK, 10).size());
        assertTrue(workflows.history(actorB, projectB, com.yunect.devflow.workitem.api.WorkItemType.TASK, 10).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> commands.transition(actorA, projectA, retryId, routed.get(actorA, projectA, retryId).version(), WorkItemStatus.BLOCKED));
        assertThrows(TenantAccessDeniedException.class, () -> workflows.get(actorA, projectB, com.yunect.devflow.workitem.api.WorkItemType.TASK));
        var guest = new TrustedRequestContext(bob, tenantA, "guest-a");
        assertThrows(ProjectAccessDeniedException.class, () -> routed.get(guest, projectA, retryId));
        var invitationId = java.util.UUID.randomUUID().toString();
        var projectJdbc = new JdbcTemplate(projectDsA);
        projectJdbc.update("INSERT INTO project_catalog (tenant_id, project_id, name, creator_issuer, creator_subject, created_at) VALUES (?,?,?,?,?,UTC_TIMESTAMP(6))",
                tenantA.value(), projectA.localId(), "Project A", alice.issuer(), alice.subject());
        projectJdbc.update("INSERT INTO project_invitations VALUES (?,?,?,?,?,?,?,UTC_TIMESTAMP(6)+INTERVAL 1 DAY,'ACCEPTED',?,?,UTC_TIMESTAMP(6))",
                tenantA.value(), projectA.localId(), invitationId, bob.issuer(), bob.subject(), tenantB.value(), "VIEW", alice.issuer(), alice.subject());
        var guestRouter = new TenantScopedProjectGuestAccess(sources, registry, membership);
        assertTrue(guestRouter.allows(bob, projectA, ProjectAction.VIEW));
        assertFalse(guestRouter.allows(bob, projectA, ProjectAction.CREATE_WORK_ITEM));
        assertFalse(guestRouter.allows(bob, projectB, ProjectAction.VIEW));
        assertFalse(guestRouter.allows(new SubjectRef("issuer", "bob", false), projectA, ProjectAction.VIEW));
        var identityFactory = org.mockito.Mockito.mock(com.yunect.devflow.security.oidc.OidcContextFactory.class);
        var authentication = org.mockito.Mockito.mock(org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken.class);
        org.mockito.Mockito.when(identityFactory.create(org.mockito.Mockito.eq(authentication), org.mockito.Mockito.eq(tenantA), org.mockito.Mockito.anyString()))
                .thenThrow(new TenantAccessDeniedException("not a tenant member"));
        org.mockito.Mockito.when(identityFactory.authenticatedSubject(authentication)).thenReturn(bob);
        var contexts = new ProjectContextFactory(identityFactory, guestRouter);
        var guestFromContextFactory = contexts.forProject(authentication, projectA);
        assertEquals("Idempotent tenant A task", routed.get(guestFromContextFactory, projectA, retryId).title());
        assertEquals("Idempotent tenant A task", routed.get(guest, projectA, retryId).title());
        assertThrows(ProjectAccessDeniedException.class, () -> commands.create(guest, new CreateWorkItemCommand(projectA, "not permitted")));
        bobActive.set(false);
        assertFalse(guestRouter.allows(bob, projectA, ProjectAction.VIEW));
        assertThrows(ProjectAccessDeniedException.class, () -> routed.get(guest, projectA, retryId));
        bobActive.set(true);
        projectJdbc.update("UPDATE project_invitations SET status='REVOKED' WHERE id=?", invitationId);
        assertFalse(guestRouter.allows(bob, projectA, ProjectAction.VIEW));
        assertThrows(TenantAccessDeniedException.class, () -> contexts.forProject(authentication, projectA));
        assertThrows(ProjectAccessDeniedException.class, () -> routed.get(guest, projectA, retryId));
        assertThrows(WorkItemOperationConflictException.class, () -> commands.create(actorA, retryId, new CreateWorkItemCommand(projectA, "different")));
        assertThrows(TenantAccessDeniedException.class, () -> commands.create(actorA, retryId, new CreateWorkItemCommand(projectB, "wrong tenant")));
        var planId = new WorkItemId(java.util.UUID.randomUUID());
        var plan = new StandaloneInitialWorkItemPlan(new CreateWorkItemCommand(projectB, "Planned B task"), bob, null, null);
        assertEquals(planId, commands.createStandaloneWithInitialPlan(actorB, planId, plan).id());
        assertEquals(planId, commands.createStandaloneWithInitialPlan(actorB, planId, plan).id());
        assertTrue(routed.list(actorA, projectA).stream().anyMatch(item -> item.title().equals("A tenant task")));
        assertTrue(routed.list(actorB, projectB).stream().anyMatch(item -> item.title().equals("B tenant task")));
        assertEquals("A tenant task", routed.get(actorA, projectA, createdA.id()).title());
        assertThrows(TenantAccessDeniedException.class, () -> routed.list(actorA, projectB));
        var planned = new WorkItemPlan("A revised task", WorkItemPriority.HIGH, null, java.time.LocalDate.of(2026, 12, 31));
        long initialPlanVersion = commands.plan(actorA, projectA, createdA.id()).version();
        commands.updatePlan(actorA, projectA, createdA.id(), initialPlanVersion, planned);
        assertEquals("A revised task", commands.plan(actorA, projectA, createdA.id()).plan().title());
        assertThrows(WorkItemOperationConflictException.class, () -> commands.updatePlan(actorA, projectA, createdA.id(), initialPlanVersion, planned));
        long currentVersion = routed.get(actorA, projectA, createdA.id()).version();
        commands.transition(actorA, projectA, createdA.id(), currentVersion, WorkItemStatus.IN_PROGRESS);
        assertEquals(WorkItemStatus.IN_PROGRESS, routed.get(actorA, projectA, createdA.id()).status());
        assertEquals(WorkItemStatus.TODO, routed.get(actorB, projectB, retryId).status());
        long assignmentVersion = routed.get(actorA, projectA, retryId).version();
        commands.assign(actorA, projectA, retryId, assignmentVersion, alice);
        assertEquals("alice", commands.assignmentHistory(actorA, projectA, retryId).getFirst().newSubject());
        assertThrows(WorkItemOperationConflictException.class, () -> commands.assign(actorA, projectA, retryId, assignmentVersion, alice));
        for (var action : List.of(ProjectAction.VIEW, ProjectAction.UPDATE_WORK_ITEM))
            projectJdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenantA.value(), projectA.localId(), carol.issuer(), carol.subject(), action.name());
        var returns = new TenantScopedWorkItemReturnService(workOnlySources, routedAccess, handoffEligibility);
        var acknowledgements = new TenantScopedWorkItemAcknowledgementService(workOnlySources, routedAccess);
        var carolActor = new TrustedRequestContext(carol, tenantA, "carol");
        var handoffRequest = java.util.UUID.randomUUID();
        var handoffVersion = returns.availability(actorA, projectA, retryId).version();
        var receipt = returns.transferTo(actorA, projectA, retryId, handoffVersion, carol, "handoff", null, null, handoffRequest);
        assertEquals(receipt, returns.transferTo(actorA, projectA, retryId, handoffVersion, carol, "handoff", null, null, handoffRequest));
        var ackRequest = java.util.UUID.randomUUID();
        assertTrue(acknowledgements.acknowledge(carolActor, projectA, retryId, receipt.version(), ackRequest).acknowledged());
        assertEquals(1, returns.history(actorA, projectA, retryId, null, 10).items().size());
        assertTrue(returns.history(actorB, projectB, retryId, null, 10).items().isEmpty());
        assertThrows(TenantAccessDeniedException.class, () -> acknowledgements.current(actorA, projectB, retryId));
        var commentId = java.util.UUID.randomUUID();
        commands.addComment(actorA, projectA, retryId, commentId, "Context for this task");
        commands.addComment(actorA, projectA, retryId, commentId, "Context for this task");
        assertEquals(1, commands.comments(actorA, projectA, retryId).size());
        assertTrue(commands.comments(actorB, projectB, retryId).isEmpty());
        assertThrows(TenantAccessDeniedException.class, () -> commands.comments(actorA, projectB, retryId));
        assertThrows(WorkItemOperationConflictException.class, () -> commands.addComment(actorA, projectA, retryId, commentId, "different"));
        assertThrows(TenantAccessDeniedException.class, () -> commands.plan(actorA, projectB, retryId));
        aliceActive.set(false);
        assertThrows(ProjectAccessDeniedException.class, () -> routed.list(actorA, projectA));
        assertThrows(ProjectAccessDeniedException.class, () -> commands.create(actorA, retryId, commandA));
        assertThrows(ProjectAccessDeniedException.class, () -> commands.comments(actorA, projectA, retryId));
        aliceActive.set(true);
        assertEquals(3, routed.list(actorA, projectA).size());
        var linkId = new WorkItemId(java.util.UUID.randomUUID());
        var linkTask = commands.create(actorA, linkId, new CreateWorkItemCommand(projectA, "Linked task A"));
        commands.create(actorB, linkId, new CreateWorkItemCommand(projectB, "Unrelated task B"));
        var foreignRequirementId = java.util.UUID.randomUUID();
        new com.yunect.devflow.requirement.internal.RequirementService(accessB, new com.yunect.devflow.requirement.internal.JdbcRequirementStore(reqDsB))
                .create(actorB, foreignRequirementId, projectB, "Only B requirement", "");
        assertThrows(IllegalArgumentException.class, () -> commands.linkRequirement(actorA, projectA, linkId, linkTask.version(), foreignRequirementId, 1));
        assertThrows(IllegalArgumentException.class, () -> commands.linkRequirement(actorA, projectA, linkId, linkTask.version(), requirementId, 2));
        commands.linkRequirement(actorA, projectA, linkId, linkTask.version(), requirementId, 1);
        assertEquals(requirementId, commands.requirementLink(actorA, projectA, linkId).requirementId());
        assertNull(commands.requirementLink(actorB, projectB, linkId));
        assertEquals(linkId, commands.linkedWorkItems(actorA, projectA, requirementId, null, 10).items().getFirst().item().id());
        assertTrue(commands.linkedWorkItems(actorB, projectB, requirementId, null, 10).items().isEmpty());
        assertThrows(TenantAccessDeniedException.class, () -> commands.requirementLink(actorA, projectB, linkId));
        requirements.revise(actorA, requirementId, projectA, 1, "A revised", "");
        assertEquals("A revised", requirements.getCurrent(actorA, projectA, requirementId).title());
        assertEquals("B requirement", requirements.getCurrent(actorB, projectB, requirementId).title());
        assertEquals(2, requirements.history(actorA, projectA, requirementId).size());
        assertThrows(com.yunect.devflow.requirement.internal.RequirementConflictException.class,
                () -> requirements.revise(actorA, requirementId, projectA, 1, "stale", ""));
        aliceActive.set(false);
        assertThrows(ProjectAccessDeniedException.class, () -> requirements.getCurrent(actorA, projectA, requirementId));
        assertThrows(ProjectAccessDeniedException.class, () -> requirements.revise(actorA, requirementId, projectA, 2, "denied", ""));
        assertThrows(ProjectAccessDeniedException.class, () -> lifecycle.get(actorA, projectA, requirementId));
        assertThrows(ProjectAccessDeniedException.class, () -> criteria.history(actorA, projectA, criteriaId, null, 10));
        assertThrows(ProjectAccessDeniedException.class, () -> commands.requirementLink(actorA, projectA, linkId));
        aliceActive.set(true);
        new JdbcTemplate(projectDsA).update("INSERT INTO project_grants VALUES (?,?,?,?,?)",
                tenantA.value(), "same-project", alice.issuer(), alice.subject(), ProjectAction.VERIFY_DEFECT.name());
        var defectId = new WorkItemId(java.util.UUID.randomUUID());
        var defectA = commands.create(actorA, defectId, new CreateWorkItemCommand(projectA, "A defect", com.yunect.devflow.workitem.api.WorkItemType.DEFECT));
        commands.create(actorB, defectId, new CreateWorkItemCommand(projectB, "B defect", com.yunect.devflow.workitem.api.WorkItemType.DEFECT));
        var assignedDefect = commands.assign(actorA, projectA, defectId, defectA.version(), alice);
        var startedDefect = commands.transition(actorA, projectA, defectId, assignedDefect.version(), WorkItemStatus.IN_PROGRESS);
        var readyDefect = commands.submitDefectForVerification(actorA, projectA, defectId, startedDefect.version(), alice);
        var verifiedDefect = commands.verifyDefect(actorA, projectA, defectId, readyDefect.version(), com.yunect.devflow.workitem.api.DefectVerificationResult.PASS, "verified");
        assertEquals(WorkItemStatus.DONE, verifiedDefect.status());
        assertEquals(1, commands.defectVerifications(actorA, projectA, defectId).size());
        assertEquals(WorkItemStatus.TODO, routed.get(actorB, projectB, defectId).status());
        assertTrue(commands.defectVerifications(actorB, projectB, defectId).isEmpty());
        assertThrows(TenantAccessDeniedException.class, () -> commands.defectVerifications(actorA, projectB, defectId));
        try (var conn = workDsA.getConnection(); var statement = conn.createStatement()) {
            assertDenied(() -> statement.executeQuery("SELECT * FROM realbwork.work_items"));
            assertDenied(() -> statement.executeQuery("SELECT * FROM realaproj.project_grants"));
            assertDenied(() -> statement.execute("CREATE TABLE realawork.unauthorized (id INT)"));
        }
        try (var admin = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", PASSWORD);
             var statement = admin.createStatement()) {
            statement.execute("CREATE USER 'pocalias'@'%' IDENTIFIED BY '" + PASSWORD + "'");
            statement.execute("GRANT SELECT ON realaproj.* TO 'pocalias'@'%'");
            statement.execute("GRANT SELECT ON realbproj.* TO 'realaproj'@'%'");
        }
        var duplicateSchema = Map.of(new TenantModuleDataSources.Key(tenantA, "project"), projectDsA,
                new TenantModuleDataSources.Key(tenantB, "project"), source("realaproj", "pocalias"));
        var duplicateAccount = Map.of(new TenantModuleDataSources.Key(tenantA, "project"), projectDsA,
                new TenantModuleDataSources.Key(tenantB, "project"), source("realbproj", "realaproj"));
        assertThrows(IllegalStateException.class, () -> TenantModuleDataSources.withVerifiedMySqlIdentities(duplicateSchema));
        assertThrows(IllegalStateException.class, () -> TenantModuleDataSources.withVerifiedMySqlIdentities(duplicateAccount));
    }

    private static void assertConcurrentTargetChange(javax.sql.DataSource source, String sql, java.util.UUID target,
            java.util.concurrent.Callable<?> change) throws Exception {
        var pool = java.util.concurrent.Executors.newSingleThreadExecutor();
        try (var connection = source.getConnection()) {
            connection.setAutoCommit(false);
            try (var update = connection.prepareStatement(sql)) {
                update.setString(1, target.toString());
                assertEquals(1, update.executeUpdate());
            }
            var started = new java.util.concurrent.CountDownLatch(1);
            var result = pool.submit(() -> { started.countDown(); return change.call(); });
            assertTrue(started.await(5, java.util.concurrent.TimeUnit.SECONDS));
            assertThrows(java.util.concurrent.TimeoutException.class, () -> result.get(1, java.util.concurrent.TimeUnit.SECONDS));
            connection.commit();
            var conflict = assertThrows(java.util.concurrent.ExecutionException.class, () -> result.get(10, java.util.concurrent.TimeUnit.SECONDS));
            assertEquals("WorkItemConflictException", conflict.getCause().getClass().getSimpleName());
        } finally { pool.shutdownNow(); }
    }

    @Test
    void realTenantMembershipSuspensionRevokesCrossModuleReviewAccess() throws Exception {
        var schemas=List.of("livectrl","liveproj","liverel");
        try(var admin=DriverManager.getConnection(MYSQL.getJdbcUrl(),"root",PASSWORD);var statement=admin.createStatement()) {
            for(var schema:schemas){
                statement.execute("CREATE DATABASE `"+schema+"`");
                statement.execute("CREATE USER '"+schema+"'@'%' IDENTIFIED BY '"+PASSWORD+"'");
                statement.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON `"+schema+"`.* TO '"+schema+"'@'%'");
                var migration=source(schema,"root");
                if(schema.equals("livectrl"))com.yunect.devflow.tenant.internal.TenantSchemaMigrator.migrate(migration);
                else if(schema.equals("liveproj"))ProjectSchemaMigrator.migrate(migration);
                else com.yunect.devflow.release.internal.ReleaseSchemaMigrator.migrate(migration);
            }
        }
        var control=source("livectrl","livectrl");var projectDb=source("liveproj","liveproj");var releaseDb=source("liverel","liverel");
        var tenant=new TenantId("live-team");var owner=new SubjectRef("local","owner",true);var reviewer=new SubjectRef("local","reviewer",true);
        new com.yunect.devflow.tenant.internal.JdbcTenantBootstrap(control).createFirst(tenant,"Team",owner);
        var registry=new com.yunect.devflow.tenant.internal.JdbcTenantRegistryRepository(control);
        var members=new com.yunect.devflow.tenant.internal.JdbcTenantMembershipRepository(control);
        var admins=new com.yunect.devflow.tenant.internal.JdbcTenantAdministrator(control,registry,members,new TenantBoundaryGuard());
        var management=new com.yunect.devflow.tenant.internal.JdbcTenantMemberAdministration(control,admins);
        var ownerContext=new TrustedRequestContext(owner,tenant,"owner");var reviewerContext=new TrustedRequestContext(reviewer,tenant,"reviewer");
        var env=new org.springframework.mock.env.MockEnvironment()
            .withProperty("spring.datasource.url",MYSQL.getJdbcUrl().replace("/poccontrol","/livectrl"))
            .withProperty("spring.datasource.username","livectrl").withProperty("spring.datasource.password",PASSWORD)
            .withProperty("devflow.data-isolation.max-connections","3")
            .withProperty("devflow.data-isolation.resources[0].tenant",tenant.value()).withProperty("devflow.data-isolation.resources[0].module","project")
            .withProperty("devflow.data-isolation.resources[0].url",MYSQL.getJdbcUrl().replace("/poccontrol","/liveproj"))
            .withProperty("devflow.data-isolation.resources[0].username","liveproj").withProperty("devflow.data-isolation.resources[0].password",PASSWORD).withProperty("devflow.data-isolation.resources[0].max-pool-size","1")
            .withProperty("devflow.data-isolation.resources[1].tenant",tenant.value()).withProperty("devflow.data-isolation.resources[1].module","release")
            .withProperty("devflow.data-isolation.resources[1].url",MYSQL.getJdbcUrl().replace("/poccontrol","/liverel"))
            .withProperty("devflow.data-isolation.resources[1].username","liverel").withProperty("devflow.data-isolation.resources[1].password",PASSWORD).withProperty("devflow.data-isolation.resources[1].max-pool-size","1");
        javax.sql.DataSource configuredProject;
        try(var pools=TenantModuleResourcePools.open(env)){
            configuredProject=pools.sources().require(ownerContext,tenant,"project");
            try(var connection=configuredProject.getConnection()){assertEquals("liveproj",connection.getCatalog());}
            assertNotSame(configuredProject,pools.sources().require(ownerContext,tenant,"release"));
            assertThrows(TenantAccessDeniedException.class,()->pools.sources().require(ownerContext,new TenantId("other"),"project"));
        }
        assertThrows(SQLException.class,configuredProject::getConnection);
        var validationOutput=new java.io.ByteArrayOutputStream();
        TenantModuleResourceValidation.run(env,new java.io.PrintStream(validationOutput));
        assertTrue(validationOutput.toString(java.nio.charset.StandardCharsets.UTF_8).contains("identity"));
        assertFalse(validationOutput.toString(java.nio.charset.StandardCharsets.UTF_8).contains(PASSWORD));
        var duplicateUrl=MYSQL.getJdbcUrl().replace("/poccontrol","/liveproj");
        var duplicateError=assertThrows(IllegalStateException.class,()->TenantModuleResourcePools.open(List.of(
            new TenantModuleResourcePools.Spec(tenant.value(),"project",duplicateUrl,"liveproj",PASSWORD,1),
            new TenantModuleResourcePools.Spec(tenant.value(),"time",duplicateUrl,"liveproj",PASSWORD,1)),2));
        assertFalse(duplicateError.toString().contains(PASSWORD));
        var executable=System.getProperty("devflow.test.executable");
        if(executable!=null && !executable.isBlank()){
            var success=runResourceValidationJar(executable,MYSQL.getJdbcUrl(),false);
            assertEquals(0,success.exit());assertTrue(success.output().contains("identity check passed"));assertFalse(success.output().contains(PASSWORD));
            var duplicate=runResourceValidationJar(executable,MYSQL.getJdbcUrl(),true);
            assertNotEquals(0,duplicate.exit());assertFalse(duplicate.output().contains("identity check passed"));assertFalse(duplicate.output().contains(PASSWORD));
        }
        management.addMember(ownerContext,tenant,reviewer);
        var project=new ProjectRef(tenant,"project");var jdbc=new JdbcTemplate(projectDb);
        for(var action:List.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT))jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),project.localId(),owner.issuer(),owner.subject(),action.name());
        jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),project.localId(),reviewer.issuer(),reviewer.subject(),"VIEW");
        var sources=TenantModuleDataSources.withVerifiedMySqlIdentities(Map.of(new TenantModuleDataSources.Key(tenant,"project"),projectDb,new TenantModuleDataSources.Key(tenant,"release"),releaseDb));
        var access=new TenantScopedProjectAccess(sources,registry,members,ds->new JdbcProjectGuestEligibility(ds,registry,members));
        var eligibility=new TenantScopedProjectSubjectEligibility(sources,registry,members,ds->new JdbcProjectGuestEligibility(ds,registry,members));
        var versions=new TenantScopedProjectReleaseVersionService(sources,access);var version=java.util.UUID.randomUUID();versions.create(ownerContext,project,version,"v1",null);
        var assignments=new TenantScopedReleaseAssignments(sources,access,versions,eligibility);var assignment=java.util.UUID.randomUUID();
        assignments.assign(ownerContext,project,version,1,assignment,reviewer.issuer(),reviewer.subject(),"review","",null);
        management.suspend(ownerContext,tenant,reviewer);
        assertFalse(eligibility.canView(reviewer,project));
        assertThrows(ProjectAccessDeniedException.class,()->assignments.respond(reviewerContext,project,assignment,java.util.UUID.randomUUID(),"APPROVED","ok"));
        assertEquals(1,assignments.summary(ownerContext,project,version).pending());
        management.restore(ownerContext,tenant,reviewer);
        assertTrue(eligibility.canView(reviewer,project));
        assertEquals("COMPLETED",assignments.respond(reviewerContext,project,assignment,java.util.UUID.randomUUID(),"APPROVED","ok").state());
        assertEquals(2,new JdbcTemplate(control).queryForObject("SELECT COUNT(*) FROM tenant_membership_events",Integer.class));
        try(var account=DriverManager.getConnection(MYSQL.getJdbcUrl().replace("/poccontrol","/liverel"),"liverel",PASSWORD);var statement=account.createStatement()){
            assertDenied(()->statement.executeQuery("SELECT * FROM liveproj.project_grants"));
            assertDenied(()->statement.executeQuery("SELECT * FROM livectrl.tenant_memberships"));
        }
    }

    private record CommandResult(int exit,String output) { }
    private static CommandResult runResourceValidationJar(String jar,String jdbc,boolean duplicate) throws Exception {
        var javaPath=java.nio.file.Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").toLowerCase(java.util.Locale.ROOT).contains("win")?"java.exe":"java").toString();
        var process=new ProcessBuilder(javaPath,"-jar",jar,"--devflow-validate-resources").redirectErrorStream(true);
        var env=process.environment();env.keySet().removeIf(k->k.toUpperCase(java.util.Locale.ROOT).startsWith("DEVFLOW_DATA_ISOLATION_"));
        env.remove("JAVA_TOOL_OPTIONS");env.put("DEVFLOW_DATA_ISOLATION_MAX_CONNECTIONS","2");
        env.put("SPRING_DATASOURCE_URL",jdbc.replace("/poccontrol","/livectrl"));env.put("SPRING_DATASOURCE_USERNAME","livectrl");env.put("SPRING_DATASOURCE_PASSWORD",PASSWORD);
        for(int i=0;i<2;i++){
            String prefix="DEVFLOW_DATA_ISOLATION_RESOURCES_"+i+"_";String schema=i==0||duplicate?"liveproj":"liverel";
            env.put(prefix+"TENANT","live-team");env.put(prefix+"MODULE",i==0?"project":"release");env.put(prefix+"URL",jdbc.replace("/poccontrol","/"+schema));
            env.put(prefix+"USERNAME",schema);env.put(prefix+"PASSWORD",PASSWORD);env.put(prefix+"MAX_POOL_SIZE","1");
        }
        var child=process.start();
        if(!child.waitFor(40,java.util.concurrent.TimeUnit.SECONDS)){child.destroyForcibly();throw new IllegalStateException("resource validation process timed out");}
        return new CommandResult(child.exitValue(),new String(child.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
    }

    private static DriverManagerDataSource source(String database, String user) {
        return new DriverManagerDataSource(MYSQL.getJdbcUrl().replace("/poccontrol", "/" + database), user, PASSWORD);
    }

    private static void assertDenied(SqlOperation operation) {
        SQLException failure = assertThrows(SQLException.class, operation::run);
        assertTrue(failure.getErrorCode() == 1142 || failure.getErrorCode() == 1044,
                () -> "Expected MySQL permission denial, got " + failure.getErrorCode());
    }

    @FunctionalInterface
    private interface SqlOperation { void run() throws SQLException; }
}
