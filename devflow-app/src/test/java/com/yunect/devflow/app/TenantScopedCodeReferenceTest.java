package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.WorkItemQueryService;
import org.junit.jupiter.api.Test;
import javax.sql.DataSource;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TenantScopedCodeReferenceTest {
 @Test void rejectsCrossTenantBeforeCodeOrWorkItemAccess(){
  var a=new TenantId("a");var b=new TenantId("b");var actor=new TrustedRequestContext(new SubjectRef("iss","alice",true),a,"r");var ds=mock(DataSource.class);var items=mock(WorkItemQueryService.class);
  var references=new TenantScopedCodeReferences(new TenantModuleDataSources(Map.of(new TenantModuleDataSources.Key(a,"code-reference"),ds)),mock(ProjectAccessPort.class),items);
  assertThrows(TenantAccessDeniedException.class,()->references.page(actor,new ProjectRef(b,"p"),UUID.randomUUID(),null,20));verifyNoInteractions(ds,items);
 }
}
