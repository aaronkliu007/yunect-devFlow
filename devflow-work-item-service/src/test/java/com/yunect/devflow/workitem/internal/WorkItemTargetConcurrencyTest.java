package com.yunect.devflow.workitem.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class WorkItemTargetConcurrencyTest {
 @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("work_race").withUsername("work_race").withPassword("test_password");
 @Test void cancelledTargetsCannotBeLinkedConcurrently() throws Exception {
  var ds=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword()); ProjectSchemaMigrator.migrate(ds); WorkItemSchemaMigrator.migrate(ds);
  var tenant=new TenantId("race");var project=new ProjectRef(tenant,"p");var subject=new SubjectRef("iss","manager",true);var actor=new TrustedRequestContext(subject,tenant,"r");
  var access=new InMemoryProjectAccessService(new TenantBoundaryGuard()); access.grant(subject,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM,ProjectAction.MANAGE_PROJECT));
  var items=new JdbcWorkItemService(ds,access,(s,p)->true);var item=items.create(actor,new CreateWorkItemCommand(project,"task"));
  var milestones=new JdbcProjectMilestone(ds,access);var iterations=new JdbcProjectIteration(ds,access);var versions=new JdbcProjectReleaseVersion(ds,access);
  var milestone=UUID.randomUUID();milestones.create(actor,project,milestone,"milestone",LocalDate.of(2026,12,31));
  var iteration=UUID.randomUUID();iterations.create(actor,project,iteration,"sprint",LocalDate.of(2026,12,1),LocalDate.of(2026,12,31));
  var version=UUID.randomUUID();versions.create(actor,project,version,"version",LocalDate.of(2026,12,31));
  var m=new WorkItemMilestoneService(ds,access,items,milestones);var i=new WorkItemIterationService(ds,access,items,iterations);var v=new WorkItemTargetVersionService(ds,access,items,versions);
  rejected(ds,"project_milestones","CANCELLED",milestone,()->m.change(actor,project,item.id(),1,0,UUID.randomUUID(),milestone,1L)); assertNull(m.get(actor,project,item.id()).targetId());
  rejected(ds,"project_iterations","CANCELLED",iteration,()->i.change(actor,project,item.id(),1,0,UUID.randomUUID(),iteration,1L)); assertNull(i.get(actor,project,item.id()).targetId());
  rejected(ds,"project_delivery_versions","ARCHIVED",version,()->v.change(actor,project,item.id(),1,0,UUID.randomUUID(),version,1L)); assertNull(v.get(actor,project,item.id()).targetId());
 }
 private static void rejected(DriverManagerDataSource ds,String table,String status,UUID target,Callable<?> action) throws Exception {
  var pool=Executors.newSingleThreadExecutor();try(var connection=ds.getConnection()) { connection.setAutoCommit(false);
   try(var update=connection.prepareStatement("UPDATE "+table+" SET status=?,revision=2 WHERE id=?")){update.setString(1,status);update.setString(2,target.toString());assertEquals(1,update.executeUpdate());}
   var started=new CountDownLatch(1);var future=pool.submit(()->{started.countDown();return action.call();});assertTrue(started.await(5,TimeUnit.SECONDS));
   try{assertThrows(TimeoutException.class,()->future.get(1,TimeUnit.SECONDS));}finally{connection.commit();}
   var failure=assertThrows(ExecutionException.class,()->future.get(10,TimeUnit.SECONDS));assertInstanceOf(WorkItemConflictException.class,failure.getCause());
  } finally{pool.shutdownNow();}
 }
}
