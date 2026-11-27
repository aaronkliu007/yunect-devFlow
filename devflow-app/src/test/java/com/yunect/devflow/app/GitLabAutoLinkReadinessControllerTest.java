package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GitLabAutoLinkReadinessControllerTest {
 @Test void checksOnlyAuthorizedProjectAndRechecksAdministrator(){
  var contexts=mock(ProjectContextFactory.class);var access=mock(ProjectAccessPort.class);var auth=mock(JwtAuthenticationToken.class);var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var admin=new TrustedRequestContext(new SubjectRef("issuer","admin",true),tenant,"r");when(contexts.forProject(auth,project)).thenReturn(admin);
  var env=new MockEnvironment().withProperty("devflow.gitlab.auto-link.enabled","true").withProperty("devflow.gitlab.auto-link.issuer","service-issuer").withProperty("devflow.gitlab.auto-link.subject","service-user");
  doAnswer(call->{TrustedRequestContext c=call.getArgument(0);ProjectAction a=call.getArgument(2);if(c.subject().subject().equals("service-user")&&a==ProjectAction.MANAGE_TEST_CASES)throw new ProjectAccessDeniedException("denied");return null;}).when(access).requireAccess(any(),eq(project),any());
  var controller=new GitLabAutoLinkReadinessController(contexts,access,env,mock(org.springframework.beans.factory.ListableBeanFactory.class));var result=controller.readiness(auth,"t","p");assertTrue(result.enabled());assertEquals("GRANTED",result.permissions().get("UPDATE_WORK_ITEM"));assertEquals("DENIED",result.permissions().get("MANAGE_TEST_CASES"));verify(access,times(2)).requireAccess(admin,project,ProjectAction.MANAGE_PROJECT);
  doThrow(new ProjectAccessDeniedException("denied")).when(access).requireAccess(admin,project,ProjectAction.MANAGE_PROJECT);assertThrows(ProjectAccessDeniedException.class,()->controller.readiness(auth,"t","p"));
  var calls=new java.util.concurrent.atomic.AtomicInteger();doAnswer(call->{if(calls.incrementAndGet()==2)throw new ProjectAccessDeniedException("revoked");return null;}).when(access).requireAccess(admin,project,ProjectAction.MANAGE_PROJECT);assertThrows(ProjectAccessDeniedException.class,()->controller.readiness(auth,"t","p"));
 }
 @Test void reportsModuleAvailabilitySeparatelyFromAuthorization(){
  var contexts=mock(ProjectContextFactory.class);var access=mock(ProjectAccessPort.class);var beans=mock(org.springframework.beans.factory.ListableBeanFactory.class);var auth=mock(JwtAuthenticationToken.class);var project=new ProjectRef(new TenantId("t"),"p");var admin=new TrustedRequestContext(new SubjectRef("issuer","admin",true),project.tenantId(),"r");when(contexts.forProject(auth,project)).thenReturn(admin);
  var env=new MockEnvironment().withProperty("devflow.gitlab.auto-link.enabled","true").withProperty("devflow.gitlab.auto-link.issuer","iss").withProperty("devflow.gitlab.auto-link.subject","svc").withProperty("devflow.work-item.api.enabled","true").withProperty("devflow.modules.test-management.enabled","true");
  when(beans.getBeanNamesForType(eq(com.yunect.devflow.workitem.api.WorkItemQueryService.class),eq(false),eq(false))).thenReturn(new String[]{"work"});when(beans.getBeanNamesForType(eq(com.yunect.devflow.code.internal.CodeReferenceService.class),eq(false),eq(false))).thenReturn(new String[]{"refs"});when(beans.getBeanNamesForType(eq(com.yunect.devflow.test.api.TestCaseSearchPort.class),eq(false),eq(false))).thenReturn(new String[0]);
  var result=new GitLabAutoLinkReadinessController(contexts,access,env,beans).readiness(auth,"t","p");assertEquals("AVAILABLE",result.sources().get("TASK"));assertEquals("AVAILABLE",result.sources().get("BUG"));assertEquals("DISABLED",result.sources().get("REQ"));assertEquals("DISABLED",result.sources().get("DESIGN"));assertEquals("UNAVAILABLE",result.sources().get("CASE"));assertEquals("GRANTED",result.permissions().get("MANAGE_TEST_CASES"));
 }
 @Test void disabledDoesNotInventServicePermissions(){var contexts=mock(ProjectContextFactory.class);var access=mock(ProjectAccessPort.class);var auth=mock(JwtAuthenticationToken.class);var project=new ProjectRef(new TenantId("t"),"p");var admin=new TrustedRequestContext(new SubjectRef("issuer","admin",true),project.tenantId(),"r");when(contexts.forProject(auth,project)).thenReturn(admin);var result=new GitLabAutoLinkReadinessController(contexts,access,new MockEnvironment(),mock(org.springframework.beans.factory.ListableBeanFactory.class)).readiness(auth,"t","p");assertFalse(result.enabled());assertTrue(result.permissions().isEmpty());}
}
