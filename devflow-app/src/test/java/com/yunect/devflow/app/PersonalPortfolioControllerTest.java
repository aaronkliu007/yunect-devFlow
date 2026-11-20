package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.*;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.personal.api.DeferredWorkPort;
import com.yunect.devflow.personal.api.PersonalWorkOrderPort;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PersonalPortfolioControllerTest {
    @Test void reportsIncompleteWhenProjectDiscoveryReachesItsBound() {
        var identities = mock(OidcContextFactory.class); var contexts = mock(ProjectContextFactory.class);
        var memberships = mock(TenantMembershipDirectoryPort.class); var projects = mock(ProjectDirectoryPort.class);
        var invitations = mock(ProjectInvitationPort.class); var workItems = mock(WorkItemQueryService.class);
        var auth = mock(JwtAuthenticationToken.class); var subject = new SubjectRef("issuer", "alice", true);
        var tenant = new TenantId("t"); var context = new TrustedRequestContext(subject, tenant, "test");
        var first = java.util.stream.IntStream.range(0, 100).mapToObj(i -> new ProjectSummary(new ProjectRef(tenant, "a" + i), "项目" + i)).toList();
        var second = java.util.stream.IntStream.range(0, 100).mapToObj(i -> new ProjectSummary(new ProjectRef(tenant, "b" + i), "项目" + i)).toList();
        when(identities.authenticatedSubject(auth)).thenReturn(subject);
        when(memberships.choices(subject)).thenReturn(new TenantChoices(List.of(new TenantChoice(tenant, "组织")), false));
        when(identities.create(eq(auth), eq(tenant), anyString())).thenReturn(context);
        when(projects.listPage(context, tenant, null, 100)).thenReturn(new ProjectPage(first, "next"));
        when(projects.listPage(context, tenant, "next", 100)).thenReturn(new ProjectPage(second, "more"));
        when(invitations.incomingPage(context, tenant, null, 100)).thenReturn(new ProjectInvitationPage(List.of(), null));
        when(contexts.forProject(eq(auth), any())).thenReturn(context);
        when(projects.get(eq(context), any())).thenAnswer(call -> new ProjectSummary(call.getArgument(1), "项目"));
        when(workItems.personalWorkPage(eq(context), any(), isNull(), eq(100))).thenReturn(new PersonalWorkPage(List.of(), null));
        var result = new PersonalPortfolioController(identities, contexts, memberships, projects, invitations, workItems, Optional.empty(), Optional.empty()).collect(auth);
        assertTrue(result.incomplete()); assertTrue(result.items().isEmpty());
        verify(workItems, times(200)).personalWorkPage(eq(context), any(), isNull(), eq(100));
    }
    @Test void discardsAllPagesForAProjectWhenAccessFailsOnALaterPage() {
        var identities = mock(OidcContextFactory.class); var contexts = mock(ProjectContextFactory.class);
        var memberships = mock(TenantMembershipDirectoryPort.class); var projects = mock(ProjectDirectoryPort.class);
        var invitations = mock(ProjectInvitationPort.class); var workItems = mock(WorkItemQueryService.class);
        var auth = mock(JwtAuthenticationToken.class); var subject = new SubjectRef("issuer", "alice", true);
        var tenant = new TenantId("t"); var project = new ProjectRef(tenant, "p");
        var context = new TrustedRequestContext(subject, tenant, "test"); var cursor = UUID.randomUUID();
        when(identities.authenticatedSubject(auth)).thenReturn(subject);
        when(memberships.choices(subject)).thenReturn(new TenantChoices(List.of(new TenantChoice(tenant, "组织")), false));
        when(identities.create(eq(auth), eq(tenant), anyString())).thenReturn(context);
        when(projects.listPage(context, tenant, null, 100)).thenReturn(new ProjectPage(List.of(new ProjectSummary(project, "项目")), null));
        when(invitations.incomingPage(context, tenant, null, 100)).thenReturn(new ProjectInvitationPage(List.of(), null));
        when(contexts.forProject(auth, project)).thenReturn(context);
        when(projects.get(context, project)).thenReturn(new ProjectSummary(project, "项目"));
        when(workItems.personalWorkPage(eq(context), eq(project), isNull(), eq(100))).thenReturn(new PersonalWorkPage(List.of(new PersonalWorkPage.Entry(new WorkItemView(new WorkItemId(cursor), project, "敏感工作"), WorkItemPriority.NORMAL, null)), cursor));
        when(workItems.personalWorkPage(eq(context), eq(project), eq(cursor), eq(100))).thenThrow(new ProjectAccessDeniedException("revoked"));
        var controller = new PersonalPortfolioController(identities, contexts, memberships, projects, invitations, workItems, Optional.empty(), Optional.empty());
        var result = controller.collect(auth);
        assertTrue(result.incomplete()); assertTrue(result.items().isEmpty());
    }
    @Test void marksOnlyAuthorizedPortfolioItemsAndReportsMarkFailure() {
        var identities=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var memberships=mock(TenantMembershipDirectoryPort.class);var projects=mock(ProjectDirectoryPort.class);var invitations=mock(ProjectInvitationPort.class);var workItems=mock(WorkItemQueryService.class);var marks=mock(DeferredWorkPort.class);var auth=mock(JwtAuthenticationToken.class);var subject=new SubjectRef("issuer","alice",true);var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var context=new TrustedRequestContext(subject,tenant,"test");var id=UUID.randomUUID();
        when(identities.authenticatedSubject(auth)).thenReturn(subject);when(memberships.choices(subject)).thenReturn(new TenantChoices(List.of(new TenantChoice(tenant,"组织")),false));when(identities.create(eq(auth),eq(tenant),anyString())).thenReturn(context);when(projects.listPage(context,tenant,null,100)).thenReturn(new ProjectPage(List.of(new ProjectSummary(project,"项目")),null));when(invitations.incomingPage(context,tenant,null,100)).thenReturn(new ProjectInvitationPage(List.of(),null));when(contexts.forProject(auth,project)).thenReturn(context);when(projects.get(context,project)).thenReturn(new ProjectSummary(project,"项目"));when(workItems.personalWorkPage(context,project,null,100)).thenReturn(new PersonalWorkPage(List.of(new PersonalWorkPage.Entry(new WorkItemView(new WorkItemId(id),project,"我的任务"),WorkItemPriority.NORMAL,null)),null));when(marks.find(subject,"t","p",List.of(id))).thenReturn(Set.of(id)).thenThrow(new IllegalStateException("unavailable"));
        var controller=new PersonalPortfolioController(identities,contexts,memberships,projects,invitations,workItems,Optional.of(marks),Optional.empty());var result=controller.collect(auth);assertTrue(result.items().getFirst().deferred());assertFalse(result.incomplete());result=controller.collect(auth);assertNull(result.items().getFirst().deferred());assertTrue(result.deferredIncomplete());assertFalse(result.incomplete());
    }
    @Test void onlyExposesRanksForCurrentlyVisibleWorkItems() {
        var identities=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var memberships=mock(TenantMembershipDirectoryPort.class);var projects=mock(ProjectDirectoryPort.class);var invitations=mock(ProjectInvitationPort.class);var workItems=mock(WorkItemQueryService.class);var orders=mock(PersonalWorkOrderPort.class);var auth=mock(JwtAuthenticationToken.class);var subject=new SubjectRef("issuer","alice",true);var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var context=new TrustedRequestContext(subject,tenant,"test");var id=UUID.randomUUID();
        when(identities.authenticatedSubject(auth)).thenReturn(subject);when(memberships.choices(subject)).thenReturn(new TenantChoices(List.of(new TenantChoice(tenant,"组织")),false));when(identities.create(eq(auth),eq(tenant),anyString())).thenReturn(context);when(projects.listPage(context,tenant,null,100)).thenReturn(new ProjectPage(List.of(new ProjectSummary(project,"项目")),null));when(invitations.incomingPage(context,tenant,null,100)).thenReturn(new ProjectInvitationPage(List.of(),null));when(contexts.forProject(auth,project)).thenReturn(context);when(projects.get(context,project)).thenReturn(new ProjectSummary(project,"项目"));when(workItems.personalWorkPage(context,project,null,100)).thenReturn(new PersonalWorkPage(List.of(new PersonalWorkPage.Entry(new WorkItemView(new WorkItemId(id),project,"我的任务"),WorkItemPriority.NORMAL,null,"等待依赖")),null));when(orders.get(subject)).thenReturn(new PersonalWorkOrderPort.Order(3,List.of(new PersonalWorkOrderPort.WorkKey("other","hidden",UUID.randomUUID()),new PersonalWorkOrderPort.WorkKey("t","p",id))));var controller=new PersonalPortfolioController(identities,contexts,memberships,projects,invitations,workItems,Optional.empty(),Optional.of(orders));var result=controller.collect(auth);assertEquals(3,result.orderRevision());assertEquals(0,result.items().getFirst().manualRank());assertEquals("等待依赖",result.items().getFirst().blockReason());assertFalse(result.orderIncomplete());
    }
}
