package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.test.api.*;
import com.yunect.devflow.test.internal.TestManagementService;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PublicNumberExportTest {
 @Test void caseExportUsesVisibleNumberAndPreservesInternalId(){
  var contexts=mock(ProjectContextFactory.class);var tests=mock(TestManagementService.class);var auth=mock(JwtAuthenticationToken.class);
  var project=new ProjectRef(new TenantId("t"),"p");var context=new TrustedRequestContext(new SubjectRef("issuer","alice",true),project.tenantId(),"request");var id=UUID.randomUUID();var requirementId=UUID.randomUUID();
  when(contexts.forProject(auth,project)).thenReturn(context);
  when(tests.page(context,project,null,100,"",null,null)).thenReturn(new TestCasePage(List.of(new TestCaseVersion(id,1,"用例","步骤","预期",requirementId,2L)),null));
  when(tests.publicNumbers(context,project,List.of(id))).thenReturn(Map.of(id,12L));
  var controller=new TestManagementController(contexts,tests);var requirements=mock(RequirementReadPort.class);when(requirements.publicNumbers(context,project,List.of(requirementId))).thenReturn(Map.of(requirementId,123L));controller.setRequirementNumbers(requirements);var csv=new String(controller.export(auth,"t","p","",null,null).getBody(),StandardCharsets.UTF_8);
  assertTrue(csv.contains("编号,内部标识"));assertTrue(csv.contains("CASE-00012"));assertTrue(csv.contains("REQ-00123"));assertTrue(csv.contains(id.toString()));assertTrue(csv.contains(requirementId.toString()));
  when(tests.publicNumbers(context,project,List.of(id))).thenReturn(Map.of());assertThrows(IllegalArgumentException.class,()->controller.export(auth,"t","p","",null,null));
  when(tests.publicNumbers(context,project,List.of(id))).thenThrow(new ProjectAccessDeniedException("revoked"));assertThrows(ProjectAccessDeniedException.class,()->controller.export(auth,"t","p","",null,null));
 }
 @Test void executionExportUsesCasePublicNumber(){
  var contexts=mock(ProjectContextFactory.class);var tests=mock(TestManagementService.class);var auth=mock(JwtAuthenticationToken.class);
  var project=new ProjectRef(new TenantId("t"),"p");var context=new TrustedRequestContext(new SubjectRef("issuer","alice",true),project.tenantId(),"request");var caseId=UUID.randomUUID();var runId=UUID.randomUUID();
  when(contexts.forProject(auth,project)).thenReturn(context);
  when(tests.projectExecutions(context,project,"ALL",null,100,null,null,null)).thenReturn(new TestHistoryPage<>(List.of(new TestManagementService.ProjectExecution(runId,caseId,1,"用例","PASS",java.time.LocalDateTime.of(2026,1,1,12,0),"issuer","user")),null));
  when(tests.publicNumbers(context,project,List.of(caseId))).thenReturn(Map.of(caseId,123L));
  var csv=new String(new TestManagementController(contexts,tests).exportExecutions(auth,"t","p","ALL",null,null,null).getBody(),StandardCharsets.UTF_8);
  assertTrue(csv.contains("CASE-00123"));assertTrue(csv.contains(caseId.toString()));assertTrue(csv.contains(runId.toString()));
 }

}
