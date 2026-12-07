package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.ProjectSchemaMigrator;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import com.yunect.devflow.test.internal.TestManagementSchemaMigrator;
import com.yunect.devflow.test.internal.TestManagementService;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.workitem.internal.JdbcWorkItemService;
import com.yunect.devflow.workitem.internal.WorkItemSchemaMigrator;
import java.sql.DriverManager;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.jdbc.core.JdbcTemplate;

@Testcontainers
class TenantScopedTestExecutionDefectsTest {
 @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("testcontrol").withUsername("testcontrol").withPassword("test_password");
 @Test void routesLinksAndReverseLookupToTheTrustedTenant() throws Exception {
  for(String schema:List.of("defecta","defectb","worka","workb","projecta","projectb")) {
   try(var admin=DriverManager.getConnection(DB.getJdbcUrl(),"root","test_password");var sql=admin.createStatement()){
    sql.execute("CREATE DATABASE `"+schema+"`");sql.execute("CREATE USER '"+schema+"'@'%' IDENTIFIED BY 'test_password'");sql.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON `"+schema+"`.* TO '"+schema+"'@'%'");
   }
   var migration=new DriverManagerDataSource(DB.getJdbcUrl().replace("/testcontrol","/"+schema),"root","test_password");
   if(schema.startsWith("work"))WorkItemSchemaMigrator.migrate(migration);else if(schema.startsWith("project"))ProjectSchemaMigrator.migrate(migration);else TestManagementSchemaMigrator.migrate(migration);
  }
  var a=new TenantId("tenant-a");var b=new TenantId("tenant-b");var alice=new SubjectRef("issuer","alice",true);var bob=new SubjectRef("issuer","bob",true);
  var pa=new ProjectRef(a,"same");var pb=new ProjectRef(b,"same");var ca=new TrustedRequestContext(alice,a,"a");var cb=new TrustedRequestContext(bob,b,"b");
  var sa=new DriverManagerDataSource(DB.getJdbcUrl().replace("/testcontrol","/defecta"),"defecta","test_password");var sb=new DriverManagerDataSource(DB.getJdbcUrl().replace("/testcontrol","/defectb"),"defectb","test_password");
  var wa=new DriverManagerDataSource(DB.getJdbcUrl().replace("/testcontrol","/worka"),"worka","test_password");var wb=new DriverManagerDataSource(DB.getJdbcUrl().replace("/testcontrol","/workb"),"workb","test_password");
  var pda=new DriverManagerDataSource(DB.getJdbcUrl().replace("/testcontrol","/projecta"),"projecta","test_password");var pdb=new DriverManagerDataSource(DB.getJdbcUrl().replace("/testcontrol","/projectb"),"projectb","test_password");
  var sources=TenantModuleDataSources.withVerifiedMySqlIdentities(Map.of(new TenantModuleDataSources.Key(a,"test-management"),sa,new TenantModuleDataSources.Key(b,"test-management"),sb,new TenantModuleDataSources.Key(a,"work-item"),wa,new TenantModuleDataSources.Key(b,"work-item"),wb,new TenantModuleDataSources.Key(a,"project"),pda,new TenantModuleDataSources.Key(b,"project"),pdb));
  for(var entry:List.of(new Object[]{pda,pa,alice},new Object[]{pdb,pb,bob}))for(var action:List.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.EXECUTE_TESTS,ProjectAction.MANAGE_TEST_CASES)){
   var project=(ProjectRef)entry[1];var subject=(SubjectRef)entry[2];new JdbcTemplate((javax.sql.DataSource)entry[0]).update("INSERT INTO project_grants VALUES (?,?,?,?,?)",project.tenantId().value(),project.localId(),subject.issuer(),subject.subject(),action.name());
  }
  TenantRegistryPort registry=id->Optional.of(new TenantRecord(id,id.value(),TenantStatus.ACTIVE,java.time.Instant.EPOCH,java.time.Instant.EPOCH));
  TenantMembershipPort membership=(subject,tenant)->subject.equals(alice)&&tenant.equals(a)||subject.equals(bob)&&tenant.equals(b);
  java.util.function.Function<javax.sql.DataSource,ProjectGuestAccessPort> guests=ds->(subject,project,action)->false;
  var access=new TenantScopedProjectAccess(sources,registry,membership,guests);
  var caseId=UUID.randomUUID();var execution=UUID.randomUUID();var defect=UUID.randomUUID();
  for(var entry:List.of(new Object[]{sa,ca,pa},new Object[]{sb,cb,pb})){
   var service=new TestManagementService((javax.sql.DataSource)entry[0],access,(actor,project,id,version)->{});
   service.create((TrustedRequestContext)entry[1],(ProjectRef)entry[2],caseId,"test","steps","expected",null,null);
   service.execute((TrustedRequestContext)entry[1],(ProjectRef)entry[2],caseId,execution,1,"FAIL","failed");
  }
  var workA=new JdbcWorkItemService(wa,access);var workB=new JdbcWorkItemService(wb,access);
  workA.create(ca,new WorkItemId(defect),new CreateWorkItemCommand(pa,"defect A",WorkItemType.DEFECT));workB.create(cb,new WorkItemId(defect),new CreateWorkItemCommand(pb,"defect B",WorkItemType.DEFECT));
  var items=new TenantScopedWorkItemQueryService(sources,access);
  var links=new TenantScopedTestExecutionDefects(sources,access,items);var request=UUID.randomUUID();
  var created=links.link(ca,pa,caseId,execution,request,defect);assertEquals(created,links.link(ca,pa,caseId,execution,request,defect));
  assertEquals(1,links.byDefect(ca,pa,defect,null,20).items().size());assertTrue(links.page(cb,pb,caseId,execution,null,20).items().isEmpty());
  links.link(cb,pb,caseId,execution,request,defect);
  assertEquals(1,links.page(cb,pb,caseId,execution,null,20).items().size());
  var removal=UUID.randomUUID();var revoked=links.unlink(ca,pa,caseId,execution,request,removal,"not related");
  assertEquals(revoked,links.unlink(ca,pa,caseId,execution,request,removal,"not related"));
  assertTrue(links.byDefect(ca,pa,defect,null,20).items().isEmpty());
  assertEquals(1,links.byDefect(cb,pb,defect,null,20).items().size());
  assertNotNull(links.history(ca,pa,caseId,execution,null,20).items().getFirst().revocation());
  assertNull(links.history(cb,pb,caseId,execution,null,20).items().getFirst().revocation());
  assertThrows(TenantAccessDeniedException.class,()->links.page(ca,pb,caseId,execution,null,20));
  new JdbcTemplate(pda).update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action='VIEW'",a.value(),pa.localId(),alice.issuer(),alice.subject());
  assertThrows(ProjectAccessDeniedException.class,()->links.byDefect(ca,pa,defect,null,20));
 }
}
