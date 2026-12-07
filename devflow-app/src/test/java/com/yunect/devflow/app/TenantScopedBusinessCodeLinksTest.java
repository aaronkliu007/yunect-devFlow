package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import javax.sql.DataSource;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TenantScopedBusinessCodeLinksTest {
 @Test void rejectsCrossTenantBeforeOpeningTheCodeStore(){
  var tenant=new TenantId("a");var actor=new TrustedRequestContext(new SubjectRef("iss","user",true),tenant,"r");var foreign=new ProjectRef(new TenantId("b"),"p");var ds=mock(DataSource.class);
  var links=new TenantScopedBusinessCodeLinks(new TenantModuleDataSources(Map.of(new TenantModuleDataSources.Key(tenant,"code-reference"),ds)));
  assertThrows(TenantAccessDeniedException.class,()->links.list(actor,foreign,"REQ",UUID.randomUUID(),null,10));
  verifyNoInteractions(ds);
 }
 @Test void repositoryRejectsOtherTenantBeforeTouchingStorage(){
  var a=new TenantId("a");var b=new TenantId("b");var actor=new TrustedRequestContext(new SubjectRef("iss","user",true),a,"r");var ds=mock(DataSource.class);
  var repositories=new TenantScopedProjectRepositories(new TenantModuleDataSources(Map.of(new TenantModuleDataSources.Key(a,"code-reference"),ds)),mock(ProjectAccessPort.class));
  assertThrows(TenantAccessDeniedException.class,()->repositories.list(actor,new ProjectRef(b,"p")));verifyNoInteractions(ds);
 }
}
