package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.test.internal.TestManagementSchemaMigrator;
import java.sql.DriverManager;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class TenantScopedTestManagementTest {
 @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("management_control").withUsername("management_control").withPassword("test_password");
 @Test void routesCompleteCoreWorkflowAndRejectsRevokedOrCrossTenantAccess() throws Exception {
  for(String schema:List.of("management_a","management_b")){
   try(var connection=DriverManager.getConnection(DB.getJdbcUrl(),"root","test_password");var sql=connection.createStatement()){
    sql.execute("CREATE DATABASE `"+schema+"`");sql.execute("CREATE USER '"+schema+"'@'%' IDENTIFIED BY 'test_password'");sql.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON `"+schema+"`.* TO '"+schema+"'@'%'");
   }
   TestManagementSchemaMigrator.migrate(source(schema,"root"));
  }
  var a=new TenantId("a");var b=new TenantId("b");var pa=new ProjectRef(a,"project");var pb=new ProjectRef(b,"project");
  var alice=new SubjectRef("issuer","alice",true);var bob=new SubjectRef("issuer","bob",true);
  var ca=new TrustedRequestContext(alice,a,"test");var cb=new TrustedRequestContext(bob,b,"test");
  var sources=TenantModuleDataSources.withVerifiedMySqlIdentities(Map.of(new TenantModuleDataSources.Key(a,"test-management"),source("management_a","management_a"),new TenantModuleDataSources.Key(b,"test-management"),source("management_b","management_b")));
  var allowed=new AtomicBoolean(true);ProjectAccessPort access=(actor,project,action)->{if(!allowed.get() || !actor.tenantId().equals(project.tenantId()))throw new ProjectAccessDeniedException("denied");};
  var provider=new StaticListableBeanFactory().getBeanProvider(RequirementReadPort.class);
  var eligibility=new ProjectSubjectEligibilityPort(){public boolean canView(SubjectRef subject,ProjectRef project){return true;} public boolean canPerform(SubjectRef subject,ProjectRef project,ProjectAction action){return action==ProjectAction.EXECUTE_TESTS;}};
  var tests=new TenantScopedTestManagement(sources,access,eligibility,provider);
  var caseId=UUID.randomUUID();var run=UUID.randomUUID();var review=UUID.randomUUID();
  tests.create(ca,pa,caseId,"A case","A steps","A expected",null,null);
  tests.create(cb,pb,caseId,"B case","B steps","B expected",null,null);
  tests.execute(ca,pa,caseId,run,1,"FAIL","failed");
  tests.execute(cb,pb,caseId,run,1,"PASS","");
  assertEquals("A case",tests.get(ca,pa,caseId,1).title());assertEquals("B case",tests.get(cb,pb,caseId,1).title());
  assertEquals("FAIL",tests.getExecution(ca,pa,caseId,run).result());assertEquals("PASS",tests.getExecution(cb,pb,caseId,run).result());
  tests.requestReview(ca,pa,caseId,review,1,alice);tests.submitReview(ca,pa,review,UUID.randomUUID(),"APPROVED","");
  assertEquals(1,tests.reviewHistory(ca,pa,caseId,null,10).items().size());assertTrue(tests.reviewHistory(cb,pb,caseId,null,10).items().isEmpty());
  var planId=UUID.randomUUID();
  tests.createPlan(ca,pa,planId,"A plan");tests.createPlan(cb,pb,planId,"B plan");
  var plan=tests.addPlanCase(ca,pa,planId,caseId,1,1);
  tests.dispatchPlan(ca,pa,planId,UUID.randomUUID(),plan.version(),alice,null);
  assertEquals(1,tests.planAssignments(ca,pa,planId).size());assertTrue(tests.planAssignments(cb,pb,planId).isEmpty());
  assertThrows(TenantAccessDeniedException.class,()->tests.get(ca,pb,caseId,1));allowed.set(false);assertThrows(ProjectAccessDeniedException.class,()->tests.getExecution(ca,pa,caseId,run));
 }
 private DriverManagerDataSource source(String schema,String user){return new DriverManagerDataSource(DB.getJdbcUrl().replace("/management_control","/"+schema),user,"test_password");}
}

