package com.yunect.devflow.requirement.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class RequirementExcelImportServiceTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("excel_import").withUsername("excel").withPassword("test_password");
 @Test void previewRequiresOwnerAndConfirmIsAtomicAndIdempotent(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());RequirementSchemaMigrator.migrate(ds);
  var tenant=new TenantId("excel");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var owner=new SubjectRef("iss","owner",true);var peer=new SubjectRef("iss","peer",true);var actor=new TrustedRequestContext(owner,tenant,"r");var peerContext=new TrustedRequestContext(peer,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(owner,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));access.grant(owner,other,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));access.grant(peer,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));
  var service=new RequirementExcelImportService(ds,access);var row=new RequirementExcelTemplate.Row();row.title="需求一";row.description="说明";var batch=service.createPreview(actor,project,List.of(row));
  assertEquals(1,service.getPreview(actor,project,batch).items().size());assertThrows(RuntimeException.class,()->service.getPreview(peerContext,project,batch));assertThrows(RuntimeException.class,()->service.getPreview(actor,other,batch));
  var request=UUID.randomUUID();var result=service.confirm(actor,project,batch,request);assertEquals(1,result.items().size());assertEquals(result,service.confirm(actor,project,batch,request));assertThrows(RuntimeException.class,()->service.confirm(actor,project,batch,UUID.randomUUID()));
  var requirements=new RequirementService(access,new JdbcRequirementStore(ds));assertEquals("需求一",requirements.getCurrent(actor,project,result.items().getFirst().id()).title());access.revoke(owner,project);assertThrows(ProjectAccessDeniedException.class,()->service.confirm(actor,project,batch,request));
 }
 @Test void identicalBatchCannotBeConfirmedTwice(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());RequirementSchemaMigrator.migrate(ds);var tenant=new TenantId("excel-dedup");var project=new ProjectRef(tenant,"p");var owner=new SubjectRef("iss","owner",true);var actor=new TrustedRequestContext(owner,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(owner,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));var service=new RequirementExcelImportService(ds,access);var row=new RequirementExcelTemplate.Row();row.title="同内容";row.description="说明";var first=service.createPreview(actor,project,List.of(row));var second=service.createPreview(actor,project,List.of(row));service.confirm(actor,project,first,UUID.randomUUID());assertThrows(RequirementConflictException.class,()->service.confirm(actor,project,second,UUID.randomUUID()));assertEquals(1,new RequirementService(access,new JdbcRequirementStore(ds)).list(actor,project).size());
 }
 @Test void concurrentConfirmCreatesEachRequirementOnce() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());RequirementSchemaMigrator.migrate(ds);var tenant=new TenantId("excel-race");var project=new ProjectRef(tenant,"p");var owner=new SubjectRef("iss","owner",true);var actor=new TrustedRequestContext(owner,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(owner,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));var service=new RequirementExcelImportService(ds,access);var row=new RequirementExcelTemplate.Row();row.title="并发需求";row.description="";var batch=service.createPreview(actor,project,List.of(row));var request=UUID.randomUUID();var gate=new java.util.concurrent.CountDownLatch(1);var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
  try{java.util.concurrent.Callable<RequirementExcelImportService.Preview> task=()->{gate.await();return service.confirm(actor,project,batch,request);};var first=pool.submit(task);var second=pool.submit(task);gate.countDown();assertEquals(first.get(10,java.util.concurrent.TimeUnit.SECONDS),second.get(10,java.util.concurrent.TimeUnit.SECONDS));assertEquals(1,new RequirementService(access,new JdbcRequirementStore(ds)).list(actor,project).size());}finally{pool.shutdownNow();}
 }
 @Test void rollsBackTheWholeBatchOnConflictAndRejectsExpiredPreview(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());RequirementSchemaMigrator.migrate(ds);var tenant=new TenantId("excel-rollback");var project=new ProjectRef(tenant,"p");var owner=new SubjectRef("iss","owner",true);var actor=new TrustedRequestContext(owner,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(owner,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));var service=new RequirementExcelImportService(ds,access);var one=new RequirementExcelTemplate.Row();one.title="一";one.description="";var two=new RequirementExcelTemplate.Row();two.title="二";two.description="";var batch=service.createPreview(actor,project,List.of(one,two));var ids=service.getPreview(actor,project,batch).items();var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);jdbc.update("INSERT INTO requirement_heads VALUES (?,?,?,1)",ids.getLast().id().toString(),"excel-rollback","p");
  assertThrows(RuntimeException.class,()->service.confirm(actor,project,batch,UUID.randomUUID()));assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM requirement_heads WHERE id=?",Integer.class,ids.getFirst().id().toString()));assertEquals("PREVIEW",service.getPreview(actor,project,batch).state());jdbc.update("UPDATE requirement_excel_batches SET expires_at=DATE_SUB(UTC_TIMESTAMP(6),INTERVAL 1 SECOND) WHERE id=?",batch.toString());assertThrows(RuntimeException.class,()->service.getPreview(actor,project,batch));assertThrows(RuntimeException.class,()->service.confirm(actor,project,batch,UUID.randomUUID()));
 }
}
