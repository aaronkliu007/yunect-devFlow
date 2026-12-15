package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.local.*;
import com.yunect.devflow.tenant.internal.JdbcTenantBootstrap;
import com.yunect.devflow.workitem.api.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;
import static org.junit.jupiter.api.Assertions.*;

/** Explicitly opt-in browser fixture, using disposable local data. */
@EnabledIfSystemProperty(named="devflow.personal-browser-harness",matches="true")
class LocalPersonalBrowserHarnessTest {
 @Test void serveUntilBrowserFinishes() throws Exception {
  var directory=Path.of(System.getenv("DEVFLOW_PERSONAL_BROWSER_DIR"));
  try(var mysql=new MySQLContainer("mysql:8.4.13").withDatabaseName("personal_browser").withUsername("personal_browser").withPassword("temporary_test_password")){
   mysql.start();
   try(var app=new SpringApplicationBuilder(DevFlowApplication.class).run("--server.address=127.0.0.1","--server.port=0","--spring.main.banner-mode=off",
    "--spring.datasource.url="+mysql.getJdbcUrl(),"--spring.datasource.username="+mysql.getUsername(),"--spring.datasource.password="+mysql.getPassword(),"--spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
    "--devflow.local-auth.enabled=true","--yun.oidc.mode=off","--devflow.authorization.mode=database","--devflow.project.api.enabled=true","--devflow.work-item.api.enabled=true","--devflow.requirement.api.enabled=true","--devflow.modules.requirement.enabled=true","--devflow.modules.design-artifact.enabled=true","--devflow.modules.personal-workbench.enabled=true","--devflow.modules.time.enabled=true","--devflow.modules.test-management.enabled=true","--devflow.modules.release.enabled=true")){
    var source=app.getBean(DataSource.class);var id=UUID.randomUUID();new LocalAccountBootstrap(source,new LocalAccountStore(source,new Pbkdf2PasswordHasher())).createFirst(id,"browser-user","temporary-password-123".toCharArray());
    var tenant=new TenantId("browser-team");var user=new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,id.toString(),true);new JdbcTenantBootstrap(source).createFirst(tenant,"本地测试团队",user);
    var actor=new TrustedRequestContext(user,tenant,"browser-fixture");var project=new ProjectRef(tenant,"personal-project");app.getBean(ProjectDirectoryPort.class).create(actor,project,"工作台测试项目");
    if("true".equalsIgnoreCase(System.getenv("DEVFLOW_PERSONAL_MANY_PROJECTS_FIXTURE"))) {
     int projectCount=Integer.parseInt(System.getenv().getOrDefault("DEVFLOW_PERSONAL_FIXTURE_PROJECT_COUNT","200"));if(projectCount<1||projectCount>200)throw new IllegalArgumentException("invalid fixture project count");
     for(int index=0;index<projectCount;index++) app.getBean(ProjectDirectoryPort.class).create(actor,new ProjectRef(tenant,String.format(Locale.ROOT,"zz-sample-%03d",index)),"测试项目 "+index);
     if("true".equalsIgnoreCase(System.getenv("DEVFLOW_PERSONAL_MANY_PROJECTS_TEST_FIXTURE"))) {
      var later=new ProjectRef(tenant,String.format(Locale.ROOT,"zz-sample-%03d",projectCount-1));var test=app.getBean(com.yunect.devflow.test.api.TestManagementPort.class);var idForCase=UUID.randomUUID();
      test.create(actor,later,idForCase,"后续项目测试待办：跨项目发现与执行交接验证","核对测试入口","成功展示",null,null);
      test.assign(actor,later,idForCase,UUID.randomUUID(),1,user,null);
     }
     if("true".equalsIgnoreCase(System.getenv("DEVFLOW_PERSONAL_MANY_PROJECTS_TIME_FIXTURE"))) {
      var later=new ProjectRef(tenant,String.format(Locale.ROOT,"zz-sample-%03d",projectCount-1));var task=app.getBean(WorkItemCommandService.class).create(actor,new CreateWorkItemCommand(later,"后续项目工时联调"));
      app.getBean(com.yunect.devflow.time.api.TimeEntryService.class).record(actor,later,new com.yunect.devflow.time.api.TimeEntryCommand(UUID.randomUUID(),task.id(),java.time.LocalDate.of(2026,12,13),java.math.BigDecimal.valueOf(2),"研发","后续项目投入"));
     }
    }
    var reviewerId=UUID.randomUUID();new LocalAccountStore(source,new Pbkdf2PasswordHasher()).create(reviewerId,"browser-tester","temporary-password-123".toCharArray());
    var reviewer=new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,reviewerId.toString(),true);
    app.getBean(com.yunect.devflow.tenant.api.TenantMemberAdministrationPort.class).addMember(actor,tenant,reviewer);
    boolean seedReturnedTime="true".equalsIgnoreCase(System.getenv("DEVFLOW_PERSONAL_TIME_RETURN_FIXTURE"));
    var reviewerPermissions=new HashSet<>(Set.of(ProjectAction.VIEW,ProjectAction.VERIFY_DEFECT,ProjectAction.EXECUTE_TESTS,ProjectAction.EDIT_REQUIREMENT));
    if("true".equalsIgnoreCase(System.getenv("DEVFLOW_PERSONAL_DEFECT_CREATE_FIXTURE")))reviewerPermissions.add(ProjectAction.CREATE_WORK_ITEM);
    if(seedReturnedTime)reviewerPermissions.addAll(Set.of(ProjectAction.VIEW_PROJECT_TIME,ProjectAction.MANAGE_PROJECT_TIME));
    app.getBean(ProjectDirectoryPort.class).replacePermissions(actor,project,reviewer,reviewerPermissions,0);
    var releaseVersion=UUID.randomUUID();app.getBean(ProjectReleaseVersionService.class).create(actor,project,releaseVersion,"发布评审联调 V1",null);
    app.getBean(com.yunect.devflow.release.api.ReleaseAssignmentPort.class).assign(actor,project,releaseVersion,1,UUID.randomUUID(),reviewer.issuer(),reviewer.subject(),"核对版本范围","测试执行记录",null);
    var developerId=UUID.randomUUID();new LocalAccountStore(source,new Pbkdf2PasswordHasher()).create(developerId,"browser-developer","temporary-password-123".toCharArray());
    var developer=new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,developerId.toString(),true);
    app.getBean(com.yunect.devflow.tenant.api.TenantMemberAdministrationPort.class).addMember(actor,tenant,developer);
    app.getBean(ProjectDirectoryPort.class).replacePermissions(actor,project,developer,Set.of(ProjectAction.VIEW,ProjectAction.UPDATE_WORK_ITEM),0);
    var item=app.getBean(WorkItemCommandService.class).create(actor,new CreateWorkItemCommand(project,"快捷开始真实联调"));
    if(seedReturnedTime){var timeEntry=UUID.randomUUID();var time=app.getBean(com.yunect.devflow.time.api.TimeEntryService.class);
     time.record(actor,project,new com.yunect.devflow.time.api.TimeEntryCommand(timeEntry,item.id(),java.time.LocalDate.now(),java.math.BigDecimal.valueOf(2),"研发","需补充交付内容"));
     var timeApprovals=app.getBean(com.yunect.devflow.time.api.TimeApprovalPort.class);
     timeApprovals.transition(actor,project,timeEntry,user.issuer(),user.subject(),1,0,UUID.randomUUID(),"SUBMIT","");
     timeApprovals.transition(new TrustedRequestContext(reviewer,tenant,"browser-fixture"),project,timeEntry,user.issuer(),user.subject(),1,1,UUID.randomUUID(),"RETURN","请补充实际完成的工作内容");}
    app.getBean(WorkItemAssignmentService.class).assign(actor,project,item.id(),item.version(),user);
    var acknowledgement=app.getBean(WorkItemAcknowledgementPort.class);var assignment=acknowledgement.current(actor,project,item.id());acknowledgement.acknowledge(actor,project,item.id(),assignment.assignmentVersion(),UUID.randomUUID());
    var blocked=app.getBean(WorkItemCommandService.class).create(actor,new CreateWorkItemCommand(project,"阻塞恢复真实联调"));
    var blockedAssigned=app.getBean(WorkItemAssignmentService.class).assign(actor,project,blocked.id(),blocked.version(),user);
    var blockedAcknowledgement=acknowledgement.current(actor,project,blocked.id());acknowledgement.acknowledge(actor,project,blocked.id(),blockedAcknowledgement.assignmentVersion(),UUID.randomUUID());
    var blockedCurrent=app.getBean(WorkItemQueryService.class).get(actor,project,blocked.id());
    app.getBean(WorkItemStatusService.class).transition(actor,project,blocked.id(),blockedCurrent.version(),WorkItemStatus.BLOCKED,"等待依赖");
    var defect=app.getBean(WorkItemCommandService.class).create(actor,new CreateWorkItemCommand(project,"复测交接真实联调",WorkItemType.DEFECT));
    var assignedDefect=app.getBean(WorkItemAssignmentService.class).assign(actor,project,defect.id(),defect.version(),user);
    var defectAssignment=acknowledgement.current(actor,project,defect.id());acknowledgement.acknowledge(actor,project,defect.id(),defectAssignment.assignmentVersion(),UUID.randomUUID());
    var defectCurrent=app.getBean(WorkItemQueryService.class).get(actor,project,defect.id());
    app.getBean(WorkItemStatusService.class).transition(actor,project,defect.id(),defectCurrent.version(),WorkItemStatus.IN_PROGRESS);
    var reopenDefect=app.getBean(WorkItemCommandService.class).create(actor,new CreateWorkItemCommand(project,"已完成缺陷重开联调",WorkItemType.DEFECT));
    var reopenAssigned=app.getBean(WorkItemAssignmentService.class).assign(actor,project,reopenDefect.id(),reopenDefect.version(),developer);
    var startedDefect=app.getBean(WorkItemStatusService.class).transition(actor,project,reopenDefect.id(),reopenAssigned.version(),WorkItemStatus.IN_PROGRESS);
    var readyDefect=app.getBean(WorkItemStatusService.class).submitDefectForVerification(actor,project,reopenDefect.id(),startedDefect.version(),reviewer);
    var reviewerContext=new TrustedRequestContext(reviewer,tenant,"browser-fixture");
    acknowledgement.acknowledge(reviewerContext,project,reopenDefect.id(),readyDefect.version(),UUID.randomUUID());
    app.getBean(WorkItemStatusService.class).verifyDefect(reviewerContext,project,reopenDefect.id(),readyDefect.version(),DefectVerificationResult.PASS,"复测通过");
    var pending=app.getBean(WorkItemCommandService.class).create(actor,new CreateWorkItemCommand(project,"待接手日期真实联调"));
    app.getBean(WorkItemAssignmentService.class).assign(actor,project,pending.id(),pending.version(),user);
    var planTask=app.getBean(WorkItemCommandService.class).create(actor,new CreateWorkItemCommand(project,"个人计划调整联调"));
    app.getBean(WorkItemAssignmentService.class).assign(actor,project,planTask.id(),planTask.version(),developer);
    var readOnlyTask=app.getBean(WorkItemCommandService.class).create(actor,new CreateWorkItemCommand(project,"只读计划权限联调"));
    app.getBean(WorkItemAssignmentService.class).assign(actor,project,readOnlyTask.id(),readOnlyTask.version(),reviewer);
    var returnDefect=app.getBean(WorkItemCommandService.class).create(actor,new CreateWorkItemCommand(project,"普通成员复测退回联调",WorkItemType.DEFECT));
    app.getBean(WorkItemAssignmentService.class).assign(actor,project,returnDefect.id(),returnDefect.version(),developer);
    var requirement=UUID.randomUUID();app.getBean(com.yunect.devflow.requirement.api.RequirementManagementPort.class).create(actor,requirement,project,"真实评审需求","核对设计成果");
    var testCase=UUID.randomUUID();var failedRun=UUID.randomUUID();var tests=app.getBean(com.yunect.devflow.test.api.TestManagementPort.class);
    boolean seedDefectPlan="true".equalsIgnoreCase(System.getenv("DEVFLOW_PERSONAL_DEFECT_PLAN_FIXTURE"));
    tests.create(actor,project,testCase,"缺陷回归用例","复现问题","保存成功",seedDefectPlan?requirement:null,seedDefectPlan?1L:null);
    tests.requestReview(actor,project,testCase,UUID.randomUUID(),1,reviewer);
    var designs=app.getBean(com.yunect.devflow.design.api.DesignArtifactPort.class);var design=UUID.randomUUID();designs.create(actor,project,design,requirement,1,"真实评审设计","https://example.com/design","请核对授权流程");designs.requestReview(actor,project,design,UUID.randomUUID(),1,reviewer);
    var acceptance=UUID.randomUUID();app.getBean(com.yunect.devflow.requirement.api.RequirementManagementPort.class).create(actor,acceptance,project,"待验收真实需求","验证交付结果");
    app.getBean(com.yunect.devflow.requirement.api.RequirementAcceptanceOwnerPort.class).change(actor,project,acceptance,1,0,UUID.randomUUID(),reviewer);
    var lifecycle=app.getBean(com.yunect.devflow.requirement.api.RequirementLifecyclePort.class);lifecycle.change(actor,project,acceptance,1,0,UUID.randomUUID(),"IN_PROGRESS","");lifecycle.change(actor,project,acceptance,1,1,UUID.randomUUID(),"READY_FOR_ACCEPTANCE","");
    tests.execute(actor,project,testCase,failedRun,1,"FAIL","初次执行失败");
    app.getBean(com.yunect.devflow.test.api.TestExecutionDefectPort.class).link(actor,project,testCase,failedRun,UUID.randomUUID(),returnDefect.id().value());
    int port=app.getEnvironment().getRequiredProperty("local.server.port",Integer.class);Files.writeString(directory.resolve("ready.txt"),Integer.toString(port),StandardOpenOption.CREATE_NEW);
    long deadline=System.nanoTime()+Duration.ofMinutes(10).toNanos();while(!Files.exists(directory.resolve("done"))&&System.nanoTime()<deadline)Thread.sleep(200);
    assertTrue(Files.exists(directory.resolve("done")),"browser test did not finish");
   }
  }
 }
}
