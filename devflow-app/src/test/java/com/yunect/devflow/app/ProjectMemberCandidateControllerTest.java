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
