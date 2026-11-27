package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
class PersonalRequirementNumbersTest {
 @Test void numberLookupIsProjectScopedAndRevocationRemovesResults(){
  var identities=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var memberships=mock(TenantMembershipDirectoryPort.class);var projects=mock(ProjectDirectoryPort.class);var invitations=mock(ProjectInvitationPort.class);var eligibility=mock(ProjectSubjectEligibilityPort.class);var owners=mock(RequirementAcceptanceOwnerPort.class);var numbers=mock(RequirementReadPort.class);var auth=mock(JwtAuthenticationToken.class);var subject=new SubjectRef("issuer","alice",true);var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var context=new TrustedRequestContext(subject,tenant,"test");var id=UUID.randomUUID();
  when(identities.authenticatedSubject(auth)).thenReturn(subject);when(memberships.choices(subject)).thenReturn(new TenantChoices(List.of(new TenantChoice(tenant,"组织")),false));when(identities.create(eq(auth),eq(tenant),anyString())).thenReturn(context);when(projects.listPage(context,tenant,null,100)).thenReturn(new ProjectPage(List.of(new ProjectSummary(project,"项目")),null));when(invitations.incomingPage(context,tenant,null,100)).thenReturn(new ProjectInvitationPage(List.of(),null));when(contexts.forProject(auth,project)).thenReturn(context);when(projects.get(context,project)).thenReturn(new ProjectSummary(project,"项目"));when(eligibility.canPerform(subject,project,ProjectAction.EDIT_REQUIREMENT)).thenReturn(true);when(owners.mine(context,project,null,100)).thenReturn(new RequirementAcceptanceWorkPage(List.of(new RequirementAcceptanceWorkPage.Item(id,1,"需求")),null));when(numbers.publicNumbers(context,project,List.of(id))).thenReturn(Map.of(id,123L));
  var controller=new PersonalRequirementAcceptanceController(identities,contexts,memberships,projects,invitations,eligibility,owners);controller.setRequirementNumbers(numbers);assertEquals(123L,controller.list(auth).result().items().getFirst().publicNumber().longValue());when(numbers.publicNumbers(context,project,List.of(id))).thenThrow(new ProjectAccessDeniedException("revoked"));assertTrue(controller.list(auth).result().items().isEmpty());
 }
}
