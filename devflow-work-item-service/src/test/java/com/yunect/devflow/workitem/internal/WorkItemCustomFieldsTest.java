package com.yunect.devflow.workitem.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class WorkItemCustomFieldsTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("custom_fields").withUsername("custom_fields").withPassword("test_password");
 @Test void preservesValuesAndEnforcesPermissionsRevisionsAndProjectScope(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());WorkItemSchemaMigrator.migrate(ds);
  var tenant=new TenantId("tenant-a");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var manager=new SubjectRef("iss","manager",true);var member=new SubjectRef("iss","member",true);var actor=new TrustedRequestContext(manager,tenant,"m");var reader=new TrustedRequestContext(member,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));access.grant(manager,other,Set.of(ProjectAction.VIEW));access.grant(member,project,Set.of(ProjectAction.VIEW));
  var work=new JdbcWorkItemService(ds,access,(s,p)->true);var item=work.create(actor,new CreateWorkItemCommand(project,"任务"));var service=new WorkItemCustomFields(ds,access);var id=UUID.randomUUID();var field=service.create(actor,project,id,"客户编号",WorkItemCustomFieldsPort.Kind.TEXT);assertEquals(field,service.create(actor,project,id,"客户编号",WorkItemCustomFieldsPort.Kind.TEXT));assertThrows(RuntimeException.class,()->service.create(reader,project,UUID.randomUUID(),"无权",WorkItemCustomFieldsPort.Kind.TEXT));assertEquals(1,service.fields(actor,project).size());assertTrue(service.fields(actor,other).isEmpty());
  var request=UUID.randomUUID();var saved=service.setValue(actor,project,item.id(),id,0,1,request,"A-123");assertEquals(1,saved.revision());assertEquals(saved,service.setValue(actor,project,item.id(),id,0,1,request,"A-123"));assertThrows(WorkItemConflictException.class,()->service.setValue(actor,project,item.id(),id,0,1,request,"different"));assertThrows(RuntimeException.class,()->service.setValue(reader,project,item.id(),id,1,1,UUID.randomUUID(),"no"));
  service.setValue(actor,project,item.id(),id,1,1,UUID.randomUUID(),"B-456");var history=service.history(actor,project,item.id(),id,null,1);assertEquals(1,history.items().size());assertEquals("B-456",history.items().getFirst().newValue());assertEquals(2,history.nextBefore());assertEquals("A-123",service.history(actor,project,item.id(),id,history.nextBefore(),1).items().getFirst().newValue());
  var disabled=service.configure(actor,project,id,1,"客户编号",false);assertFalse(disabled.enabled());assertThrows(WorkItemConflictException.class,()->service.setValue(actor,project,item.id(),id,2,1,UUID.randomUUID(),"B"));assertEquals("B-456",service.values(actor,project,item.id()).getFirst().value());assertThrows(WorkItemConflictException.class,()->service.configure(actor,project,id,1,"客户编号",true));
  var configurationHistory=service.fieldHistory(actor,project,id,null,1);assertEquals(2,configurationHistory.items().getFirst().revision());assertFalse(configurationHistory.items().getFirst().enabled());assertEquals(2,configurationHistory.nextBefore());assertEquals(1,service.fieldHistory(actor,project,id,configurationHistory.nextBefore(),1).items().getFirst().revision());assertThrows(RuntimeException.class,()->service.fieldHistory(reader,project,id,null,50));assertThrows(RuntimeException.class,()->service.fieldHistory(actor,other,id,null,50));
  var number=service.create(actor,project,UUID.randomUUID(),"预估",WorkItemCustomFieldsPort.Kind.NUMBER);assertThrows(IllegalArgumentException.class,()->service.setValue(actor,project,item.id(),number.id(),0,1,UUID.randomUUID(),"2e4"));service.setValue(actor,project,item.id(),number.id(),0,1,UUID.randomUUID(),"12.5");
  var date=service.create(actor,project,UUID.randomUUID(),"日期",WorkItemCustomFieldsPort.Kind.DATE);assertThrows(IllegalArgumentException.class,()->service.setValue(actor,project,item.id(),date.id(),0,1,UUID.randomUUID(),"2026-02-30"));
  assertThrows(RuntimeException.class,()->service.values(reader,other,item.id()));var jdbc=new JdbcTemplate(ds);assertEquals(3,jdbc.queryForObject("SELECT COUNT(*) FROM work_item_custom_events",Integer.class));assertEquals(4,jdbc.queryForObject("SELECT COUNT(*) FROM work_item_custom_field_changes",Integer.class));
 }
}
