package com.yunect.devflow.app;
import com.yunect.devflow.design.api.*;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
class PersonalDesignReviewNumbersTest {
 @Test void attachesVisibleNumbersAndDropsProjectWhenAccessIsRevoked(){
  var identities=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var memberships=mock(TenantMembershipDirectoryPort.class);var projects=mock(ProjectDirectoryPort.class);var invitations=mock(ProjectInvitationPort.class);var access=mock(ProjectAccessPort.class);var reviews=mock(DesignReviewQueryPort.class);var numbers=mock(DesignArtifactSearchPort.class);var auth=mock(JwtAuthenticationToken.class);
  var user=new SubjectRef("iss","alice",true);var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var context=new TrustedRequestContext(user,tenant,"r");var artifact=UUID.randomUUID();var review=new DesignReview(UUID.randomUUID(),artifact,1,"方案",UUID.randomUUID(),1,"iss","alice","PENDING",null,null,java.time.LocalDateTime.now(),null);
  when(identities.authenticatedSubject(auth)).thenReturn(user);when(memberships.choices(user)).thenReturn(new TenantChoices(List.of(new TenantChoice(tenant,"组织")),false));when(identities.create(eq(auth),eq(tenant),anyString())).thenReturn(context);when(contexts.forProject(auth,project)).thenReturn(context);when(projects.listPage(context,tenant,null,100)).thenReturn(new ProjectPage(List.of(new ProjectSummary(project,"项目")),null));when(invitations.incomingPage(context,tenant,null,100)).thenReturn(new ProjectInvitationPage(List.of(),null));when(projects.get(context,project)).thenReturn(new ProjectSummary(project,"项目"));when(reviews.myReviews(context,project,null,100)).thenReturn(new DesignReviewPage(List.of(review),null));when(numbers.publicNumbers(context,project,List.of(artifact))).thenReturn(Map.of(artifact,123L));
  var controller=new PersonalDesignReviewsController(identities,contexts,memberships,projects,invitations,access,reviews);controller.setNumbers(numbers);var result=controller.list(auth).result();assertFalse(result.incomplete());assertEquals(123L,result.items().getFirst().publicNumber());when(reviews.myRequestedReviewResults(context,project,null,100)).thenReturn(new DesignReviewPage(List.of(review),null));when(reviews.myReviewDispositions(context,project,List.of(review.id()))).thenReturn(Map.of(review.id(),new DesignReviewDisposition(review.id(),0,false)));var requested=controller.requestedResults(auth).result();assertEquals(123L,requested.items().getFirst().publicNumber());assertFalse(requested.items().getFirst().disposition().handled());verify(reviews).myRequestedReviewResults(context,project,null,100);
  when(numbers.publicNumbers(context,project,List.of(artifact))).thenThrow(new ProjectAccessDeniedException("revoked"));var denied=controller.list(auth).result();assertTrue(denied.incomplete());assertTrue(denied.items().isEmpty());var deniedResults=controller.requestedResults(auth).result();assertTrue(deniedResults.incomplete());assertTrue(deniedResults.items().isEmpty());
 }
}
