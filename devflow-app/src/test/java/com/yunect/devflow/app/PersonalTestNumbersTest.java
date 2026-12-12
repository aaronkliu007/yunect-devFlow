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
class PersonalTestNumbersTest {
 @Test void numbersAreBatchedWithinAuthorizedProjects(){
  var identities=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var memberships=mock(TenantMembershipDirectoryPort.class);var projects=mock(ProjectDirectoryPort.class);var invitations=mock(ProjectInvitationPort.class);var access=mock(ProjectAccessPort.class);var assignments=mock(TestAssignmentQueryPort.class);var reviews=mock(TestReviewQueryPort.class);var numbers=mock(TestCaseSearchPort.class);var auth=mock(JwtAuthenticationToken.class);var subject=new SubjectRef("issuer","alice",true);var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var context=new TrustedRequestContext(subject,tenant,"test");var id=UUID.randomUUID();
  when(identities.authenticatedSubject(auth)).thenReturn(subject);when(memberships.choices(subject)).thenReturn(new TenantChoices(List.of(new TenantChoice(tenant,"组织")),false));when(identities.create(eq(auth),eq(tenant),anyString())).thenReturn(context);when(projects.listPage(context,tenant,null,100)).thenReturn(new ProjectPage(List.of(new ProjectSummary(project,"项目")),null));when(invitations.incomingPage(context,tenant,null,100)).thenReturn(new ProjectInvitationPage(List.of(),null));when(contexts.forProject(auth,project)).thenReturn(context);when(projects.get(context,project)).thenReturn(new ProjectSummary(project,"项目"));when(numbers.publicNumbers(context,project,List.of(id))).thenReturn(Map.of(id,123L));
  var assignment=new TestAssignment(UUID.randomUUID(),id,1,"用例","issuer","alice",null,"PENDING",null,null);when(assignments.myAssignmentsPage(context,project,null,100)).thenReturn(new TestAssignmentPage(List.of(assignment),null));var a=new PersonalTestAssignmentsController(identities,contexts,memberships,projects,invitations,access,assignments);a.setCaseNumbers(numbers);assertEquals(123L,a.list(auth).result().items().getFirst().caseNumber().longValue());
  var review=new TestReview(UUID.randomUUID(),id,1,"用例","issuer","alice","PENDING",null,null,null,null);when(reviews.myReviews(context,project,null,100)).thenReturn(new TestReviewPage(List.of(review),null));var result=new TestReview(UUID.randomUUID(),id,1,"用例","issuer","bob","COMPLETED","CHANGES_REQUESTED","补充边界",null,null);when(reviews.myRequestedReviewResults(context,project,null,100)).thenReturn(new TestReviewPage(List.of(result),null));when(reviews.myReviewDispositions(context,project,List.of(result.id()))).thenReturn(Map.of(result.id(),new TestReviewDisposition(result.id(),1,true)));var r=new PersonalTestReviewsController(identities,contexts,memberships,projects,invitations,access,reviews);r.setCaseNumbers(numbers);assertEquals(123L,r.list(auth).result().items().getFirst().caseNumber().longValue());assertEquals(result,r.requestedResults(auth).result().items().getFirst().review());assertTrue(r.requestedResults(auth).result().items().getFirst().disposition().handled());assertEquals(123L,r.requestedResults(auth).result().items().getFirst().caseNumber().longValue());doThrow(new ProjectAccessDeniedException("revoked")).when(numbers).publicNumbers(context,project,List.of(id));assertTrue(r.list(auth).result().items().isEmpty());assertTrue(r.requestedResults(auth).result().items().isEmpty());
 }
}
