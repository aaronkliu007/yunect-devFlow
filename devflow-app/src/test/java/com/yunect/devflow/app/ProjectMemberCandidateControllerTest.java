package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProjectMemberCandidateControllerTest {
    @Test void localSearchContinuesAfterFiveSparsePages() {
        var contexts=mock(ProjectContextFactory.class);var access=mock(ProjectAccessPort.class);var directory=mock(TenantMembershipDirectoryPort.class);var accounts=mock(com.yunect.devflow.security.local.LocalAccountStore.class);var memberships=mock(TenantMembershipPort.class);var auth=mock(JwtAuthenticationToken.class);
        var project=new ProjectRef(new TenantId("t"),"p");var context=new TrustedRequestContext(new SubjectRef("issuer","manager",true),project.tenantId(),"r");when(contexts.forProject(auth,project)).thenReturn(context);var issuer=LocalSecurityConfiguration.LOCAL_ISSUER;
        var target=java.util.UUID.randomUUID();for(int n=0;n<5;n++)when(directory.activeSubjects(context,project.tenantId(),issuer,n==0?null:"cursor"+(n-1),100)).thenReturn(new TenantMemberSubjectPage(List.of(),"cursor"+n));
        when(directory.activeSubjects(context,project.tenantId(),issuer,"cursor4",100)).thenReturn(new TenantMemberSubjectPage(List.of(target.toString()),null));
        when(accounts.names(List.of(target))).thenReturn(java.util.Map.of(target,"alice"));when(accounts.displayNames(List.of(target))).thenReturn(java.util.Map.of(target,"Alice"));when(memberships.isAllowed(new SubjectRef(issuer,target.toString(),true),project.tenantId())).thenReturn(true);
        var controller=new ProjectMemberCandidateController(contexts,access,directory);controller.localDirectory(accounts,memberships);var first=controller.local(auth,"t","p","ali",null).result();assertTrue(first.items().isEmpty());assertEquals("cursor4",first.nextCursor());var second=controller.local(auth,"t","p","ali",first.nextCursor()).result();assertEquals(target.toString(),second.items().getFirst().subject());assertNull(second.nextCursor());
    }
    @Test void localCandidatePageRechecksManagementPermissionAndFiltersTenantMembers() {
        var contexts=mock(ProjectContextFactory.class);var access=mock(ProjectAccessPort.class);var directory=mock(TenantMembershipDirectoryPort.class);var accounts=mock(com.yunect.devflow.security.local.LocalAccountStore.class);var memberships=mock(TenantMembershipPort.class);var auth=mock(JwtAuthenticationToken.class);
        var project=new ProjectRef(new TenantId("t"),"p");var context=new TrustedRequestContext(new SubjectRef("issuer","manager",true),project.tenantId(),"r");when(contexts.forProject(auth,project)).thenReturn(context);
        var a=java.util.UUID.randomUUID();var b=java.util.UUID.randomUUID();var issuer=LocalSecurityConfiguration.LOCAL_ISSUER;
        when(directory.activeSubjects(context,project.tenantId(),issuer,null,100)).thenReturn(new TenantMemberSubjectPage(List.of(a.toString(),b.toString()),null));
        when(accounts.names(List.of(a,b))).thenReturn(java.util.Map.of(a,"alice",b,"alina"));when(accounts.displayNames(List.of(a,b))).thenReturn(java.util.Map.of(a,"Alice",b,"Alina"));
        when(memberships.isAllowed(new SubjectRef(issuer,a.toString(),true),project.tenantId())).thenReturn(true);
        var controller=new ProjectMemberCandidateController(contexts,access,directory);controller.localDirectory(accounts,memberships);var page=controller.local(auth,"t","p","ali",null).result();assertEquals(List.of(a.toString()),page.items().stream().map(TenantMemberCandidate::subject).toList());assertNull(page.nextCursor());
        verify(memberships).isAllowed(new SubjectRef(issuer,a.toString(),true),project.tenantId());verify(memberships).isAllowed(new SubjectRef(issuer,b.toString(),true),project.tenantId());
        verify(access,times(2)).requireAccess(context,project,ProjectAction.MANAGE_PROJECT);
        reset(access);doNothing().doThrow(new ProjectAccessDeniedException("revoked")).when(access).requireAccess(context,project,ProjectAction.MANAGE_PROJECT);
        assertThrows(ProjectAccessDeniedException.class,()->controller.local(auth,"t","p","ali",null));
    }
    @Test void checksProjectManagementBeforeAndAfterReadingCandidates() {
        var contexts=mock(ProjectContextFactory.class);var access=mock(ProjectAccessPort.class);var directory=mock(TenantMembershipDirectoryPort.class);var auth=mock(JwtAuthenticationToken.class);
        var project=new ProjectRef(new TenantId("t"),"p");var context=new TrustedRequestContext(new SubjectRef("issuer","manager",true),project.tenantId(),"r");when(contexts.forProject(auth,project)).thenReturn(context);
        when(directory.searchMembers(context,project.tenantId(),"ali")).thenReturn(new TenantMemberCandidates(List.of(new TenantMemberCandidate("iss","alice")),false));
        var controller=new ProjectMemberCandidateController(contexts,access,directory);controller.search(auth,"t","p","ali");
        verify(access,times(2)).requireAccess(context,project,ProjectAction.VIEW);verify(access,times(2)).requireAccess(context,project,ProjectAction.MANAGE_PROJECT);
        reset(access);doNothing().doThrow(new ProjectAccessDeniedException("revoked")).when(access).requireAccess(context,project,ProjectAction.MANAGE_PROJECT);
        assertThrows(ProjectAccessDeniedException.class,()->controller.search(auth,"t","p","ali"));
    }
}
