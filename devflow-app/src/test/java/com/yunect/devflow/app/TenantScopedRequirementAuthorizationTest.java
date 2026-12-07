package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import javax.sql.DataSource;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TenantScopedRequirementAuthorizationTest {
 @Test void delegatesAuthorizationWithoutAccessingProjectDatabase(){
  var tenant=new TenantId("a");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(new TenantId("b"),"p");
  var actor=new TrustedRequestContext(new SubjectRef("iss","user",true),tenant,"r");
  var sources=new TenantModuleDataSources(Map.of(new TenantModuleDataSources.Key(tenant,"requirement"),mock(DataSource.class)));
  var access=mock(ProjectAccessPort.class);doThrow(new ProjectAccessDeniedException("denied")).when(access).requireAccess(any(),any(),any());
  var read=mock(RequirementReadPort.class);var id=UUID.randomUUID();
  var requirements=new TenantScopedRequirementService(sources,access);
  var criteria=new TenantScopedRequirementCriteria(sources,access,read);
  var lifecycle=new TenantScopedRequirementLifecycle(sources,access,read);
  assertThrows(ProjectAccessDeniedException.class,()->requirements.getCurrent(actor,project,id));
  assertThrows(ProjectAccessDeniedException.class,()->criteria.get(actor,project,id,1));
  assertThrows(ProjectAccessDeniedException.class,()->lifecycle.get(actor,project,id));
  verify(access,atLeast(3)).requireAccess(eq(actor),eq(project),eq(ProjectAction.VIEW));
  assertThrows(TenantAccessDeniedException.class,()->requirements.getCurrent(actor,other,id));
 }
}
