package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.*;
import com.yunect.devflow.test.internal.TestManagementService;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
class DeliveryQualityOverviewControllerTest {
 @Test void omitsDeniedProjectsAndMarksFailedSourcesIncomplete(){var identities=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var memberships=mock(TenantMembershipDirectoryPort.class);var projects=mock(ProjectDirectoryPort.class);var invitations=mock(ProjectInvitationPort.class);var access=mock(ProjectAccessPort.class);var work=mock(TestManagementService.class);var auth=mock(JwtAuthenticationToken.class);var subject=new SubjectRef("issuer","alice",true);var tenant=new TenantId("t");var valid=new ProjectRef(tenant,"valid");var denied=new ProjectRef(tenant,"denied");var failed=new ProjectRef(tenant,"failed");var context=new TrustedRequestContext(subject,tenant,"test");when(identities.authenticatedSubject(auth)).thenReturn(subject);when(memberships.choices(subject)).thenReturn(new TenantChoices(List.of(new TenantChoice(tenant,"组织")),false));when(identities.create(eq(auth),eq(tenant),anyString())).thenReturn(context);when(projects.listPage(context,tenant,null,100)).thenReturn(new ProjectPage(List.of(new ProjectSummary(valid,"可见"),new ProjectSummary(denied,"无权"),new ProjectSummary(failed,"失败")),null));when(invitations.incomingPage(context,tenant,null,100)).thenReturn(new ProjectInvitationPage(List.of(),null));when(contexts.forProject(eq(auth),any())).thenReturn(context);when(projects.get(eq(context),any())).thenAnswer(c->new ProjectSummary(c.getArgument(1),"项目"));doThrow(new ProjectAccessDeniedException("denied")).when(access).requireAccess(context,denied,ProjectAction.VIEW);when(work.executionCounts(context,valid,LocalDate.of(2026,11,1),null)).thenReturn(Map.of("PASS",3L));when(work.executionCounts(context,failed,LocalDate.of(2026,11,1),null)).thenThrow(new IllegalStateException("unavailable"));var result=new DeliveryQualityOverviewController(identities,contexts,memberships,projects,invitations,access,work).list(auth,LocalDate.of(2026,11,1),null).result();assertTrue(result.incomplete());assertEquals(1,result.items().size());assertEquals(valid,result.items().getFirst().project().project());assertEquals(3,result.items().getFirst().counts().get("PASS"));verify(work,never()).executionCounts(context,denied,LocalDate.of(2026,11,1),null);}
}
