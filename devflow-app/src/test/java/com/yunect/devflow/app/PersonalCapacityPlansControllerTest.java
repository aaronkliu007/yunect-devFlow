package com.yunect.devflow.app;
import com.yunect.devflow.capacity.api.ProjectCapacityPlanPort;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
class PersonalCapacityPlansControllerTest {
 @Test void returnsOnlyStillAuthorizedPersonalPlans(){var ids=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var memberships=mock(TenantMembershipDirectoryPort.class);var projects=mock(ProjectDirectoryPort.class);var invitations=mock(ProjectInvitationPort.class);var plans=mock(ProjectCapacityPlanPort.class);var auth=mock(JwtAuthenticationToken.class);var subject=new SubjectRef("iss","alice",true);var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(subject,tenant,"r");var date=LocalDate.of(2026,11,22);var summary=new ProjectSummary(project,"项目");when(ids.authenticatedSubject(auth)).thenReturn(subject);when(ids.create(eq(auth),eq(tenant),anyString())).thenReturn(actor);when(memberships.choices(subject)).thenReturn(new TenantChoices(List.of(new TenantChoice(tenant,"组织")),false));when(projects.listPage(actor,tenant,null,100)).thenReturn(new ProjectPage(List.of(summary),null));when(invitations.incomingPage(actor,tenant,null,100)).thenReturn(new ProjectInvitationPage(List.of(),null));when(contexts.forProject(auth,project)).thenReturn(actor);when(projects.get(actor,project)).thenReturn(summary,summary).thenThrow(new ProjectAccessDeniedException("revoked"));when(plans.mine(actor,project,date)).thenReturn(new ProjectCapacityPlanPort.Plan("iss","alice",date,1,new BigDecimal("4"),"","iss","manager",LocalDateTime.now()));var result=new PersonalCapacityPlansController(ids,contexts,memberships,projects,invitations,plans).list(auth,date).result();assertTrue(result.items().isEmpty());assertTrue(result.incomplete());verify(plans).mine(actor,project,date);}
}
