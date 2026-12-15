package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.*;
import com.yunect.devflow.test.api.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PersonalTestAssignmentBatchControllerTest {
 @Test void temporaryProjectFailureDoesNotSkipItsAssignmentsOnRetry() throws Exception {
  var identities=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var memberships=mock(TenantMembershipDirectoryPort.class);var projects=mock(ProjectDirectoryPort.class);var invitations=mock(ProjectInvitationPort.class);var access=mock(ProjectAccessPort.class);var tests=mock(TestAssignmentQueryPort.class);var numbers=mock(TestCaseSearchPort.class);var auth=mock(JwtAuthenticationToken.class);
  var tenant=new TenantId("t");var user=new SubjectRef("issuer","alice",true);var context=new TrustedRequestContext(user,tenant,"test");var project=new ProjectRef(tenant,"p");var id=UUID.randomUUID();
  when(identities.authenticatedSubject(auth)).thenReturn(user);when(identities.create(eq(auth),eq(tenant),anyString())).thenReturn(context);when(contexts.forProject(auth,project)).thenReturn(context);
  when(memberships.choicesPage(user,null,1)).thenReturn(new TenantChoicePage(List.of(new TenantChoice(tenant,"组织")),null,false));when(memberships.choicesPage(user,"t",1)).thenReturn(new TenantChoicePage(List.of(),null,false));when(projects.listPage(context,tenant,null,30)).thenReturn(new ProjectPage(List.of(new ProjectSummary(project,"项目")),null));when(invitations.incomingPage(context,tenant,null,30)).thenReturn(new ProjectInvitationPage(List.of(),null));when(projects.get(context,project)).thenReturn(new ProjectSummary(project,"项目"));
  when(tests.myAssignmentsPage(context,project,null,100)).thenThrow(new IllegalStateException("database unavailable")).thenReturn(new TestAssignmentPage(List.of(new TestAssignment(id,id,1,"待办","issuer","alice",null,"PENDING",null,null)),null));when(numbers.publicNumbers(eq(context),eq(project),anyList())).thenReturn(Map.of(id,1L));
  var controller=new PersonalTestAssignmentBatchController(identities,contexts,memberships,projects,invitations,access,tests);controller.setNumbers(numbers);
  assertThrows(IllegalStateException.class,()->controller.collect(auth,null));var retry=controller.collect(auth,null);assertFalse(retry.incomplete());assertEquals(List.of(id),retry.items().stream().map(row->row.assignment().id()).toList());
  when(tests.myAssignmentsPage(context,project,null,100)).thenThrow(new IllegalStateException("database unavailable"));
  org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(controller).build().perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/my/test-assignments/batches").principal(auth)).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isServiceUnavailable());
 }
 @Test void traversesAssignmentPagesWithinOneProject(){
  var identities=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var memberships=mock(TenantMembershipDirectoryPort.class);var projects=mock(ProjectDirectoryPort.class);var invitations=mock(ProjectInvitationPort.class);var access=mock(ProjectAccessPort.class);var tests=mock(TestAssignmentQueryPort.class);var numbers=mock(TestCaseSearchPort.class);var auth=mock(JwtAuthenticationToken.class);
  var tenant=new TenantId("t");var user=new SubjectRef("issuer","alice",true);var context=new TrustedRequestContext(user,tenant,"test");var project=new ProjectRef(tenant,"p");var first=UUID.randomUUID();var second=UUID.randomUUID();
  when(identities.authenticatedSubject(auth)).thenReturn(user);when(identities.create(eq(auth),eq(tenant),anyString())).thenReturn(context);when(contexts.forProject(auth,project)).thenReturn(context);
  when(memberships.choicesPage(user,null,1)).thenReturn(new TenantChoicePage(List.of(new TenantChoice(tenant,"组织")),null,false));when(memberships.choicesPage(user,"t",1)).thenReturn(new TenantChoicePage(List.of(),null,false));when(projects.listPage(context,tenant,null,30)).thenReturn(new ProjectPage(List.of(new ProjectSummary(project,"项目")),null));when(invitations.incomingPage(context,tenant,null,30)).thenReturn(new ProjectInvitationPage(List.of(),null));when(projects.get(context,project)).thenReturn(new ProjectSummary(project,"项目"));
  when(tests.myAssignmentsPage(context,project,null,100)).thenReturn(new TestAssignmentPage(List.of(new TestAssignment(first,first,1,"第一项","issuer","alice",null,"PENDING",null,null)),first));
  when(tests.myAssignmentsPage(context,project,first,100)).thenReturn(new TestAssignmentPage(List.of(new TestAssignment(second,second,1,"第二项","issuer","alice",null,"PENDING",null,null)),null));
  when(numbers.publicNumbers(eq(context),eq(project),anyList())).thenAnswer(call->{List<UUID> ids=call.getArgument(2);return Map.of(ids.getFirst(),1L);});
  var controller=new PersonalTestAssignmentBatchController(identities,contexts,memberships,projects,invitations,access,tests);controller.setNumbers(numbers);var batch=controller.collect(auth,null);
  assertFalse(batch.incomplete());assertNull(batch.nextCursor());assertEquals(Set.of(first,second),batch.items().stream().map(row->row.assignment().id()).collect(java.util.stream.Collectors.toSet()));
 }
 @Test void traversesMoreThanTwoHundredProjectsAndRechecksPermissions(){
  var identities=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var memberships=mock(TenantMembershipDirectoryPort.class);var projects=mock(ProjectDirectoryPort.class);var invitations=mock(ProjectInvitationPort.class);var access=mock(ProjectAccessPort.class);var tests=mock(TestAssignmentQueryPort.class);var numbers=mock(TestCaseSearchPort.class);var auth=mock(JwtAuthenticationToken.class);
  var tenant=new TenantId("t");var user=new SubjectRef("issuer","alice",true);var context=new TrustedRequestContext(user,tenant,"test");var refs=new ArrayList<ProjectRef>();for(int i=0;i<205;i++)refs.add(new ProjectRef(tenant,String.format("p%03d",i)));
  when(identities.authenticatedSubject(auth)).thenReturn(user);when(identities.create(eq(auth),eq(tenant),anyString())).thenReturn(context);when(contexts.forProject(eq(auth),any())).thenReturn(context);
  when(memberships.choicesPage(user,null,1)).thenReturn(new TenantChoicePage(List.of(new TenantChoice(tenant,"组织")),null,false));when(memberships.choicesPage(user,"t",1)).thenReturn(new TenantChoicePage(List.of(),null,false));
  when(projects.listPage(eq(context),eq(tenant),nullable(String.class),eq(30))).thenAnswer(call->{String after=call.getArgument(2);int start=after==null?0:Integer.parseInt(after.substring(1))+1,end=Math.min(start+30,refs.size());return new ProjectPage(refs.subList(start,end).stream().map(ref->new ProjectSummary(ref,ref.localId())).toList(),end<refs.size()?refs.get(end-1).localId():null);});
  when(invitations.incomingPage(context,tenant,null,30)).thenReturn(new ProjectInvitationPage(List.of(),null));when(projects.get(eq(context),any())).thenAnswer(call->new ProjectSummary(call.getArgument(1),"项目"));
  when(tests.myAssignmentsPage(eq(context),any(),isNull(),eq(100))).thenAnswer(call->{ProjectRef ref=call.getArgument(1);var id=UUID.nameUUIDFromBytes(ref.localId().getBytes(java.nio.charset.StandardCharsets.UTF_8));return new TestAssignmentPage(List.of(new TestAssignment(id,id,1,ref.localId(),"issuer","alice",null,"PENDING",null,null)),null);});
  when(numbers.publicNumbers(eq(context),any(),anyList())).thenAnswer(call->{List<UUID> ids=call.getArgument(2);return Map.of(ids.getFirst(),1L);});
  var controller=new PersonalTestAssignmentBatchController(identities,contexts,memberships,projects,invitations,access,tests);controller.setNumbers(numbers);
  var seen=new HashSet<ProjectRef>();String cursor=null;int count=0;do{var batch=controller.collect(auth,cursor);assertFalse(batch.incomplete());batch.items().forEach(row->seen.add(row.project().project()));cursor=batch.nextCursor();assertTrue(++count<20);}while(cursor!=null);
  assertEquals(new HashSet<>(refs),seen);assertTrue(count>1);
  var denied=new PersonalTestAssignmentBatchController.ProjectKey("t","p001");doThrow(new ProjectAccessDeniedException("revoked")).when(access).requireAccess(context,refs.get(1),ProjectAction.EXECUTE_TESTS);
  assertEquals(List.of(denied),controller.validate(auth,new PersonalTestAssignmentBatchController.ValidateRequest(List.of(denied))).result().denied());
  assertThrows(IllegalArgumentException.class,()->controller.collect(auth,"!"));
 }
}
