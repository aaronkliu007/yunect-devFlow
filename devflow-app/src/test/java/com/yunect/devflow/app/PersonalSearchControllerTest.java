package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.*;
import com.yunect.devflow.test.api.TestCaseSearchPort;
import com.yunect.devflow.design.api.DesignArtifactSearchPort;
import com.yunect.devflow.workitem.api.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PersonalSearchControllerTest {
 @Test void searchesBothObjectTypesAndDiscardsRevokedProject(){
  var identities=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var memberships=mock(TenantMembershipDirectoryPort.class);var projects=mock(ProjectDirectoryPort.class);var invitations=mock(ProjectInvitationPort.class);var requirements=mock(RequirementReadPort.class);var work=mock(WorkItemQueryService.class);var cases=mock(TestCaseSearchPort.class);var artifacts=mock(DesignArtifactSearchPort.class);var auth=mock(JwtAuthenticationToken.class);var actor=new SubjectRef("iss","alice",true);var tenant=new TenantId("t");var ref=new ProjectRef(tenant,"p");var context=new TrustedRequestContext(actor,tenant,"req");var reqId=UUID.randomUUID();var taskId=UUID.randomUUID();
  when(identities.authenticatedSubject(auth)).thenReturn(actor);when(memberships.choices(actor)).thenReturn(new TenantChoices(List.of(new TenantChoice(tenant,"组织")),false));when(identities.create(eq(auth),eq(tenant),anyString())).thenReturn(context);when(projects.listPage(context,tenant,null,100)).thenReturn(new ProjectPage(List.of(new ProjectSummary(ref,"项目")),null));when(invitations.incomingPage(context,tenant,null,100)).thenReturn(new ProjectInvitationPage(List.of(),null));when(contexts.forProject(auth,ref)).thenReturn(context);when(projects.get(context,ref)).thenReturn(new ProjectSummary(ref,"项目"));when(requirements.searchPage(context,ref,null,10,"登录")).thenReturn(new RequirementPage(List.of(new RequirementVersion(reqId,ref,2,"登录需求","不得进入搜索结果的正文")),"cursor"));when(work.searchWorkItems(eq(context),eq(ref),any(),isNull(),eq(10))).thenReturn(new WorkItemPage(List.of(new WorkItemView(new WorkItemId(taskId),ref,"登录任务")),null));when(cases.searchCases(context,ref,null,10,"登录")).thenReturn(new TestCaseSearchPort.Page(List.of(new TestCaseSearchPort.Hit(UUID.randomUUID(),2,"登录用例")),null));when(artifacts.searchArtifacts(context,ref,null,10,"登录")).thenReturn(new DesignArtifactSearchPort.Page(List.of(new DesignArtifactSearchPort.Hit(UUID.randomUUID(),3,reqId,2,"登录原型")),null));
  var controller=new PersonalSearchController(identities,contexts,memberships,projects,invitations,Optional.of(requirements),Optional.of(work),Optional.of(cases),Optional.of(artifacts),true,true,true,true);var result=controller.search(auth," 登录 ");assertFalse(result.incomplete());assertEquals(4,result.groups().size());assertEquals("cursor",result.groups().getFirst().nextCursor());assertEquals("登录需求",result.groups().getFirst().items().getFirst().title());
  clearInvocations(requirements,work,cases,artifacts);var workOnly=new PersonalSearchController(identities,contexts,memberships,projects,invitations,Optional.of(requirements),Optional.of(work),Optional.of(cases),Optional.of(artifacts),false,true,false,false);var workResult=workOnly.search(auth,"登录");assertEquals(1,workResult.groups().size());verifyNoInteractions(requirements,cases,artifacts);assertThrows(IllegalArgumentException.class,()->workOnly.page(auth,"t","p","REQUIREMENT","登录",null));
  clearInvocations(requirements,work,cases,artifacts);var testOnly=new PersonalSearchController(identities,contexts,memberships,projects,invitations,Optional.of(requirements),Optional.of(work),Optional.of(cases),Optional.of(artifacts),false,false,true,false);var testResult=testOnly.search(auth,"登录");assertEquals(1,testResult.groups().size());assertEquals("TEST_CASE",testResult.groups().getFirst().kind());verifyNoInteractions(requirements,work,artifacts);assertThrows(IllegalArgumentException.class,()->testOnly.page(auth,"t","p","DESIGN_ARTIFACT","登录",null));
  when(projects.get(context,ref)).thenReturn(new ProjectSummary(ref,"项目")).thenThrow(new SecurityException());var revoked=controller.search(auth,"登录");assertTrue(revoked.groups().isEmpty());assertTrue(revoked.incomplete());assertThrows(IllegalArgumentException.class,()->controller.search(auth,"  "));
 }
 @Test void pageAlwaysRechecksProjectAfterQuery(){
  var identities=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var memberships=mock(TenantMembershipDirectoryPort.class);var projects=mock(ProjectDirectoryPort.class);var invitations=mock(ProjectInvitationPort.class);var work=mock(WorkItemQueryService.class);var auth=mock(JwtAuthenticationToken.class);var actor=new SubjectRef("iss","alice",true);var ref=new ProjectRef(new TenantId("t"),"p");var context=new TrustedRequestContext(actor,ref.tenantId(),"req");when(identities.authenticatedSubject(auth)).thenReturn(actor);when(contexts.forProject(auth,ref)).thenReturn(context);when(projects.get(context,ref)).thenReturn(new ProjectSummary(ref,"项目")).thenThrow(new SecurityException());when(work.searchWorkItems(eq(context),eq(ref),any(),isNull(),eq(10))).thenReturn(new WorkItemPage(List.of(),null));var controller=new PersonalSearchController(identities,contexts,memberships,projects,invitations,Optional.empty(),Optional.of(work),Optional.empty(),Optional.empty(),false,true,false,false);assertThrows(SecurityException.class,()->controller.page(auth,"t","p","WORK_ITEM","需求",null));
 }
}
