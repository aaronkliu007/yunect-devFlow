package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.*;
import com.yunect.devflow.weekly.internal.JdbcWeeklyReport;
import com.yunect.devflow.weekly.internal.JdbcWeeklySnapshot;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
class DeliveryWeeklyOverviewControllerTest {
 @Test void omitsDeniedProjectsAndMarksFailedSourcesIncomplete(){var identities=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var memberships=mock(TenantMembershipDirectoryPort.class);var projects=mock(ProjectDirectoryPort.class);var invitations=mock(ProjectInvitationPort.class);var access=mock(ProjectAccessPort.class);var work=mock(JdbcWeeklyReport.class);var snapshots=mock(JdbcWeeklySnapshot.class);var auth=mock(JwtAuthenticationToken.class);var subject=new SubjectRef("issuer","alice",true);var tenant=new TenantId("t");var valid=new ProjectRef(tenant,"valid");var denied=new ProjectRef(tenant,"denied");var failed=new ProjectRef(tenant,"failed");var context=new TrustedRequestContext(subject,tenant,"test");when(identities.authenticatedSubject(auth)).thenReturn(subject);when(memberships.choices(subject)).thenReturn(new TenantChoices(List.of(new TenantChoice(tenant,"组织")),false));when(identities.create(eq(auth),eq(tenant),anyString())).thenReturn(context);when(projects.listPage(context,tenant,null,100)).thenReturn(new ProjectPage(List.of(new ProjectSummary(valid,"可见"),new ProjectSummary(denied,"无权"),new ProjectSummary(failed,"失败")),null));when(invitations.incomingPage(context,tenant,null,100)).thenReturn(new ProjectInvitationPage(List.of(),null));when(contexts.forProject(eq(auth),any())).thenReturn(context);when(projects.get(eq(context),any())).thenAnswer(c->new ProjectSummary(c.getArgument(1),"项目"));doThrow(new ProjectAccessDeniedException("denied")).when(access).requireAccess(context,denied,ProjectAction.MANAGE_PROJECT);var week=LocalDate.of(2026,11,16);when(work.progress(context,valid,week)).thenReturn(new JdbcWeeklyReport.Progress("DRAFT",true,"lead",null,null));when(work.progress(context,failed,week)).thenThrow(new IllegalStateException("unavailable"));var result=new DeliveryWeeklyOverviewController(identities,contexts,memberships,projects,invitations,access,work,snapshots).list(auth,week).result();assertTrue(result.incomplete());assertEquals(1,result.items().size());assertEquals(valid,result.items().getFirst().project().project());assertEquals("DRAFT",result.items().getFirst().progress().state());verify(work,never()).progress(context,denied,week);verify(snapshots,never()).get(context,denied,week);}
}
