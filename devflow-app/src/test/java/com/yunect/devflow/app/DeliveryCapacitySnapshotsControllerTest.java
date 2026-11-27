package com.yunect.devflow.app;
import com.yunect.devflow.capacity.api.*;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
class DeliveryCapacitySnapshotsControllerTest {
 @Test void omitsUnauthorizedProjectsAndDoesNotCallMissingSnapshotAFailure(){var ids=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var members=mock(TenantMembershipDirectoryPort.class);var projects=mock(ProjectDirectoryPort.class);var invitations=mock(ProjectInvitationPort.class);var access=mock(ProjectAccessPort.class);var snapshots=mock(ProjectCapacitySnapshotPort.class);var attempts=mock(ProjectCapacitySnapshotAttemptsPort.class);var auth=mock(JwtAuthenticationToken.class);var subject=new SubjectRef("iss","alice",true);var tenant=new TenantId("t");var actor=new TrustedRequestContext(subject,tenant,"r");var good=new ProjectRef(tenant,"good");var denied=new ProjectRef(tenant,"denied");var date=LocalDate.of(2026,11,22);when(ids.authenticatedSubject(auth)).thenReturn(subject);when(ids.create(eq(auth),eq(tenant),anyString())).thenReturn(actor);when(members.choices(subject)).thenReturn(new TenantChoices(List.of(new TenantChoice(tenant,"组织")),false));when(projects.listPage(actor,tenant,null,100)).thenReturn(new ProjectPage(List.of(new ProjectSummary(good,"可见"),new ProjectSummary(denied,"受限")),null));when(invitations.incomingPage(actor,tenant,null,100)).thenReturn(new ProjectInvitationPage(List.of(),null));when(contexts.forProject(eq(auth),any())).thenReturn(actor);when(projects.get(actor,good)).thenReturn(new ProjectSummary(good,"可见"));doThrow(new ProjectAccessDeniedException("denied")).when(access).requireAccess(actor,denied,ProjectAction.VIEW_PROJECT_TIME);when(attempts.list(actor,good,date)).thenReturn(new ProjectCapacitySnapshotAttemptsPort.Page(List.of(),false));var result=new DeliveryCapacitySnapshotsController(ids,contexts,members,projects,invitations,access,snapshots,attempts).list(auth,date).result();assertEquals(1,result.items().size());assertEquals("NOT_CAPTURED",result.items().getFirst().snapshotState());assertNull(result.items().getFirst().latestOutcome());verify(snapshots,never()).get(actor,denied,date);}
}
