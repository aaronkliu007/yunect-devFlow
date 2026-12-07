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
    "--devflow.local-auth.enabled=true","--yun.oidc.mode=off","--devflow.authorization.mode=database","--devflow.project.api.enabled=true","--devflow.work-item.api.enabled=true","--devflow.modules.personal-workbench.enabled=true")){
    var source=app.getBean(DataSource.class);var id=UUID.randomUUID();new LocalAccountBootstrap(source,new LocalAccountStore(source,new Pbkdf2PasswordHasher())).createFirst(id,"browser-user","temporary-password-123".toCharArray());
    var tenant=new TenantId("browser-team");var user=new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,id.toString(),true);new JdbcTenantBootstrap(source).createFirst(tenant,"本地测试团队",user);
    var actor=new TrustedRequestContext(user,tenant,"browser-fixture");var project=new ProjectRef(tenant,"personal-project");app.getBean(ProjectDirectoryPort.class).create(actor,project,"工作台测试项目");
    var reviewerId=UUID.randomUUID();new LocalAccountStore(source,new Pbkdf2PasswordHasher()).create(reviewerId,"browser-tester","temporary-password-123".toCharArray());
    var reviewer=new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,reviewerId.toString(),true);
    app.getBean(com.yunect.devflow.tenant.api.TenantMemberAdministrationPort.class).addMember(actor,tenant,reviewer);
    app.getBean(ProjectDirectoryPort.class).replacePermissions(actor,project,reviewer,Set.of(ProjectAction.VIEW,ProjectAction.VERIFY_DEFECT),0);
    var item=app.getBean(WorkItemCommandService.class).create(actor,new CreateWorkItemCommand(project,"快捷开始真实联调"));
    app.getBean(WorkItemAssignmentService.class).assign(actor,project,item.id(),item.version(),user);
    var acknowledgement=app.getBean(WorkItemAcknowledgementPort.class);var assignment=acknowledgement.current(actor,project,item.id());acknowledgement.acknowledge(actor,project,item.id(),assignment.assignmentVersion(),UUID.randomUUID());
    var blocked=app.getBean(WorkItemCommandService.class).create(actor,new CreateWorkItemCommand(project,"阻塞恢复真实联调"));
    var blockedAssigned=app.getBean(WorkItemAssignmentService.class).assign(actor,project,blocked.id(),blocked.version(),user);
    var blockedAcknowledgement=acknowledgement.current(actor,project,blocked.id());acknowledgement.acknowledge(actor,project,blocked.id(),blockedAcknowledgement.assignmentVersion(),UUID.randomUUID());
    app.getBean(WorkItemStatusService.class).transition(actor,project,blocked.id(),blockedAssigned.version(),WorkItemStatus.BLOCKED,"等待依赖");
    var defect=app.getBean(WorkItemCommandService.class).create(actor,new CreateWorkItemCommand(project,"复测交接真实联调",WorkItemType.DEFECT));
    var assignedDefect=app.getBean(WorkItemAssignmentService.class).assign(actor,project,defect.id(),defect.version(),user);
    var defectAssignment=acknowledgement.current(actor,project,defect.id());acknowledgement.acknowledge(actor,project,defect.id(),defectAssignment.assignmentVersion(),UUID.randomUUID());
    app.getBean(WorkItemStatusService.class).transition(actor,project,defect.id(),assignedDefect.version(),WorkItemStatus.IN_PROGRESS);
    int port=app.getEnvironment().getRequiredProperty("local.server.port",Integer.class);Files.writeString(directory.resolve("ready.txt"),Integer.toString(port),StandardOpenOption.CREATE_NEW);
    long deadline=System.nanoTime()+Duration.ofMinutes(5).toNanos();while(!Files.exists(directory.resolve("done"))&&System.nanoTime()<deadline)Thread.sleep(200);
    assertTrue(Files.exists(directory.resolve("done")),"browser test did not finish");
   }
  }
 }
}
