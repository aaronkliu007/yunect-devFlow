package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.*;
import com.yunect.devflow.weekly.internal.JdbcWeeklyAttempts;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
class DeliveryWeeklyAttemptsControllerTest {
 @Test void onlyReturnsAuthorizedProjectsAndMarksTruncation(){
  var ids=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var memberships=mock(TenantMembershipDirectoryPort.class);var projects=mock(ProjectDirectoryPort.class);var invitations=mock(ProjectInvitationPort.class);var access=mock(ProjectAccessPort.class);var attempts=mock(JdbcWeeklyAttempts.class);var auth=mock(JwtAuthenticationToken.class);var subject=new SubjectRef("iss","alice",true);var tenant=new TenantId("t");var visible=new ProjectRef(tenant,"p");var denied=new ProjectRef(tenant,"x");var actor=new TrustedRequestContext(subject,tenant,"r");var week=LocalDate.of(2026,11,16);var when=Instant.parse("2026-11-23T01:00:00Z");var id=UUID.randomUUID();
  when(ids.authenticatedSubject(auth)).thenReturn(subject);when(ids.create(eq(auth),eq(tenant),anyString())).thenReturn(actor);when(memberships.choices(subject)).thenReturn(new TenantChoices(List.of(new TenantChoice(tenant,"组织")),false));when(projects.listPage(actor,tenant,null,100)).thenReturn(new ProjectPage(List.of(new ProjectSummary(visible,"项目"),new ProjectSummary(denied,"不可见")),null));when(invitations.incomingPage(actor,tenant,null,100)).thenReturn(new ProjectInvitationPage(List.of(),null));when(contexts.forProject(eq(auth),any())).thenReturn(actor);when(projects.get(actor,visible)).thenReturn(new ProjectSummary(visible,"项目"));doThrow(new ProjectAccessDeniedException("denied")).when(access).requireAccess(actor,denied,ProjectAction.MANAGE_PROJECT);var entry=new JdbcWeeklyAttempts.Attempt(id,"CAPTURE",when,"FAILED",null,"iss","bot");when(attempts.page(actor,visible,week,null,100)).thenReturn(new JdbcWeeklyAttempts.Page(List.of(entry),new JdbcWeeklyAttempts.Cursor(when,"CAPTURE",id)));
  var result=new DeliveryWeeklyAttemptsController(ids,contexts,memberships,projects,invitations,access,attempts).list(auth,week).result();assertTrue(result.incomplete());assertEquals(1,result.items().size());assertEquals("FAILED",result.items().getFirst().attempt().outcome());verify(attempts,never()).page(actor,denied,week,null,100);
 }
}
