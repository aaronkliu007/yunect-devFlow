package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.*;
import com.yunect.devflow.release.api.ReleaseAssignmentPort;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
class PersonalReleaseReviewsControllerTest {
 @Test void aggregatesOnlyProjectsStillVisibleAndFlagsTruncation(){var ids=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var memberships=mock(TenantMembershipDirectoryPort.class);var projects=mock(ProjectDirectoryPort.class);var invitations=mock(ProjectInvitationPort.class);var assignments=mock(ReleaseAssignmentPort.class);var auth=mock(JwtAuthenticationToken.class);var subject=new SubjectRef("iss","alice",true);var tenant=new TenantId("t");var good=new ProjectRef(tenant,"p");var denied=new ProjectRef(tenant,"x");var actor=new TrustedRequestContext(subject,tenant,"r");when(ids.authenticatedSubject(auth)).thenReturn(subject);when(ids.create(eq(auth),eq(tenant),anyString())).thenReturn(actor);when(memberships.choices(subject)).thenReturn(new TenantChoices(List.of(new TenantChoice(tenant,"组织")),false));when(projects.listPage(actor,tenant,null,100)).thenReturn(new ProjectPage(List.of(new ProjectSummary(good,"项目"),new ProjectSummary(denied,"不可见")),null));when(invitations.incomingPage(actor,tenant,null,100)).thenReturn(new ProjectInvitationPage(List.of(),null));when(contexts.forProject(eq(auth),any())).thenReturn(actor);when(projects.get(actor,good)).thenReturn(new ProjectSummary(good,"项目"));when(projects.get(actor,denied)).thenThrow(new ProjectAccessDeniedException("denied"));var row=new ReleaseAssignmentPort.Assignment(1,UUID.randomUUID(),UUID.randomUUID(),1,"V1","iss","alice","PENDING",null,null,Instant.now(),null,"boss",null);when(assignments.mine(actor,good,null,100)).thenReturn(new ReleaseAssignmentPort.Page(List.of(row),1L));var result=new PersonalReleaseReviewsController(ids,contexts,memberships,projects,invitations,assignments).list(auth).result();assertEquals(1,result.items().size());assertTrue(result.incomplete());verify(assignments,never()).mine(actor,denied,null,100);when(assignments.myRequestedResults(actor,good,null,100)).thenReturn(new ReleaseAssignmentPort.Page(List.of(row),1L));when(assignments.myRequestedResults(actor,good,1L,100)).thenReturn(new ReleaseAssignmentPort.Page(List.of(),null));when(assignments.myDispositions(eq(actor),eq(good),anyList())).thenReturn(Map.of(row.id(),new ReleaseAssignmentPort.Disposition(row.id(),0,false)));var requested=new PersonalReleaseReviewsController(ids,contexts,memberships,projects,invitations,assignments).requestedResults(auth).result();assertEquals(1,requested.items().size());assertFalse(requested.incomplete());verify(assignments,never()).myRequestedResults(eq(actor),eq(denied),any(),anyInt());}
}
