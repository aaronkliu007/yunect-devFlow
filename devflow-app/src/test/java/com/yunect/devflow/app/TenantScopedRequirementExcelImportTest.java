package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import javax.sql.DataSource;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TenantScopedRequirementExcelImportTest {
 @Test void templateUsesAuthenticatedTenantAndRequiresProjectPermission() {
  var a=new TenantId("a");var b=new TenantId("b");var project=new ProjectRef(a,"p");var other=new ProjectRef(b,"p");
  var actor=new TrustedRequestContext(new SubjectRef("iss","alice",true),a,"r");
  var source=mock(DataSource.class);var access=mock(ProjectAccessPort.class);
  var imports=new TenantScopedRequirementExcelImport(new TenantModuleDataSources(Map.of(new TenantModuleDataSources.Key(a,"requirement"),source)),access);
  assertTrue(imports.template(actor,project).length>0);verify(access).requireAccess(actor,project,ProjectAction.EDIT_REQUIREMENT);
  assertThrows(TenantAccessDeniedException.class,()->imports.template(actor,other));
 }
}
