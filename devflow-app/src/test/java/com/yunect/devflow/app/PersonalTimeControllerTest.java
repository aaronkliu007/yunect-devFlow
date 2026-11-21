package com.yunect.devflow.app;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.*;
import com.yunect.devflow.time.api.*;
import com.yunect.devflow.workitem.api.WorkItemId;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PersonalTimeControllerTest {
    @Test void discardsAllProjectRowsWhenAContinuingPageLosesAccess() {
        var identities = mock(OidcContextFactory.class); var contexts = mock(ProjectContextFactory.class);
        var memberships = mock(TenantMembershipDirectoryPort.class); var projects = mock(ProjectDirectoryPort.class);
        var invitations = mock(ProjectInvitationPort.class); var entries = mock(TimeEntryService.class);
        var auth = mock(JwtAuthenticationToken.class); var actor = new SubjectRef("issuer", "alice", true);
        var tenant = new TenantId("t"); var project = new ProjectRef(tenant, "p"); var context = new TrustedRequestContext(actor, tenant, "r");
        when(identities.authenticatedSubject(auth)).thenReturn(actor);
        when(memberships.choices(actor)).thenReturn(new TenantChoices(List.of(new TenantChoice(tenant, "组织")), false));
        when(identities.create(eq(auth), eq(tenant), anyString())).thenReturn(context);
        when(projects.listPage(context, tenant, null, 100)).thenReturn(new ProjectPage(List.of(new ProjectSummary(project, "项目")), null));
        when(invitations.incomingPage(context, tenant, null, 100)).thenReturn(new ProjectInvitationPage(List.of(), null));
        when(contexts.forProject(auth, project)).thenReturn(context); when(projects.get(context, project)).thenReturn(new ProjectSummary(project, "项目"));
        var entry = new TimeEntryView(UUID.randomUUID(), new WorkItemId(UUID.randomUUID()), LocalDate.of(2026, 11, 19), BigDecimal.ONE, "研发", "内容", 1, false);
        when(entries.myPage(eq(context), eq(project), any(), isNull(), eq(100))).thenReturn(new TimeEntryPage(List.of(new ProjectTimeEntry(entry, "issuer", "alice")), "next"));
        when(entries.myPage(eq(context), eq(project), any(), eq("next"), eq(100))).thenThrow(new ProjectAccessDeniedException("revoked"));
        var controller = new PersonalTimeController(identities, contexts, memberships, projects, invitations, entries);
        var json = new ObjectMapper().valueToTree(controller.list(auth, null, null));
        assertTrue(json.path("result").path("incomplete").asBoolean());
        assertEquals(0, json.path("result").path("items").size());
        assertThrows(IllegalArgumentException.class, () -> controller.list(auth, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 11, 1)));
        assertThrows(IllegalArgumentException.class, () -> controller.export(auth, null, null));
    }

    @Test void exportsFreshPersonalRecordsWithSafeSpreadsheetCells() {
        var identities = mock(OidcContextFactory.class); var contexts = mock(ProjectContextFactory.class);
        var memberships = mock(TenantMembershipDirectoryPort.class); var projects = mock(ProjectDirectoryPort.class);
        var invitations = mock(ProjectInvitationPort.class); var entries = mock(TimeEntryService.class);
        var auth = mock(JwtAuthenticationToken.class); var actor = new SubjectRef("issuer", "alice", true);
        var tenant = new TenantId("t"); var project = new ProjectRef(tenant, "p"); var context = new TrustedRequestContext(actor, tenant, "r");
        when(identities.authenticatedSubject(auth)).thenReturn(actor);
        when(memberships.choices(actor)).thenReturn(new TenantChoices(List.of(new TenantChoice(tenant, "组织")), false));
        when(identities.create(eq(auth), eq(tenant), anyString())).thenReturn(context);
        var summary = new ProjectSummary(project, "=恶意项目");
        when(projects.listPage(context, tenant, null, 100)).thenReturn(new ProjectPage(List.of(summary), null));
        when(invitations.incomingPage(context, tenant, null, 100)).thenReturn(new ProjectInvitationPage(List.of(), null));
        when(contexts.forProject(auth, project)).thenReturn(context); when(projects.get(context, project)).thenReturn(summary);
        var entry = new TimeEntryView(UUID.randomUUID(), new WorkItemId(UUID.randomUUID()), LocalDate.of(2026, 11, 19), BigDecimal.ONE, "研发", "=1+1", 2, true);
        when(entries.myPage(eq(context), eq(project), any(), isNull(), eq(100))).thenReturn(new TimeEntryPage(List.of(new ProjectTimeEntry(entry, "issuer", "alice")), null));
        var controller = new PersonalTimeController(identities, contexts, memberships, projects, invitations, entries);
        var response = controller.export(auth, LocalDate.of(2026, 11, 1), null);
        assertTrue(response.getBody().startsWith("\uFEFF"));
        assertTrue(response.getBody().contains("\"'=恶意项目\""));
        assertTrue(response.getBody().contains("\"'=1+1\""));
        assertTrue(response.getBody().contains("已作废"));
        assertTrue(response.getHeaders().getContentType().toString().contains("text/csv"));
    }
    @Test void filtersPersonalTimeAndExportByTheSameStatus(){
        var identities=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var memberships=mock(TenantMembershipDirectoryPort.class);var projects=mock(ProjectDirectoryPort.class);var invitations=mock(ProjectInvitationPort.class);var entries=mock(TimeEntryService.class);var auth=mock(JwtAuthenticationToken.class);var actor=new SubjectRef("issuer","status-user",true);var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var context=new TrustedRequestContext(actor,tenant,"r");var summary=new ProjectSummary(project,"项目");
        when(identities.authenticatedSubject(auth)).thenReturn(actor);when(memberships.choices(actor)).thenReturn(new TenantChoices(List.of(new TenantChoice(tenant,"组织")),false));when(identities.create(eq(auth),eq(tenant),anyString())).thenReturn(context);when(projects.listPage(context,tenant,null,100)).thenReturn(new ProjectPage(List.of(summary),null));when(invitations.incomingPage(context,tenant,null,100)).thenReturn(new ProjectInvitationPage(List.of(),null));when(contexts.forProject(auth,project)).thenReturn(context);when(projects.get(context,project)).thenReturn(summary);
        var active=new TimeEntryView(UUID.randomUUID(),new WorkItemId(UUID.randomUUID()),LocalDate.of(2026,11,19),BigDecimal.ONE,"研发","有效记录",1,false);var voided=new TimeEntryView(UUID.randomUUID(),new WorkItemId(UUID.randomUUID()),LocalDate.of(2026,11,19),BigDecimal.ONE,"研发","作废记录",2,true);when(entries.myPage(eq(context),eq(project),any(),isNull(),eq(100))).thenReturn(new TimeEntryPage(List.of(new ProjectTimeEntry(active,"issuer","status-user"),new ProjectTimeEntry(voided,"issuer","status-user")),null));var controller=new PersonalTimeController(identities,contexts,memberships,projects,invitations,entries);
        var result=new ObjectMapper().findAndRegisterModules().valueToTree(controller.list(auth,null,null,"active"));assertEquals(1,result.path("result").path("items").size());assertEquals("有效记录",result.path("result").path("items").get(0).path("entry").path("description").asText());var csv=controller.export(auth,null,null,"active").getBody();assertTrue(csv.contains("有效记录"));assertFalse(csv.contains("作废记录"));csv=controller.export(auth,null,null,"voided").getBody();assertFalse(csv.contains("有效记录"));assertTrue(csv.contains("作废记录"));assertThrows(IllegalArgumentException.class,()->controller.list(auth,null,null,"garbage"));
    }

}
