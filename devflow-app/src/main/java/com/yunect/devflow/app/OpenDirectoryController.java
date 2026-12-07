package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantChoicePage;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import java.util.UUID;
import java.util.LinkedHashMap;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

/** Project discovery never substitutes for the authorization on an object read. */
@RestController
@RequestMapping("/api/open/v1/tenants")
@ConditionalOnExpression("'${devflow.local-auth.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class OpenDirectoryController {
    private final OidcContextFactory identities;
    private final TenantMembershipDirectoryPort memberships;
    private final ProjectDirectoryPort projects;
    private final ProjectInvitationPort invitations;
    private final ProjectContextFactory projectContexts;
    public OpenDirectoryController(OidcContextFactory identities,TenantMembershipDirectoryPort memberships,ProjectDirectoryPort projects,ProjectInvitationPort invitations,ProjectContextFactory projectContexts) {
        this.identities=identities;this.memberships=memberships;this.projects=projects;this.invitations=invitations;this.projectContexts=projectContexts;
    }
    @GetMapping public ApiResponse<TenantChoicePage> tenants(JwtAuthenticationToken actor,@RequestParam(required=false) String after,@RequestParam(defaultValue="50") int limit) {
        return ApiResponse.success(memberships.choicesPage(identities.authenticatedSubject(actor),after,limit));
    }
    @GetMapping("/{tenant}/projects") public ApiResponse<ProjectPage> projects(JwtAuthenticationToken actor,@PathVariable("tenant") String tenant,@RequestParam(required=false) String after,@RequestParam(defaultValue="50") int limit) {
        var id=new TenantId(tenant);
        return ApiResponse.success(projects.listPage(identities.create(actor,id,UUID.randomUUID().toString()),id,after,limit));
    }
    public record InvitedPage(List<ProjectSummary> items,ProjectInvitationCursor nextCursor) { public InvitedPage { items=List.copyOf(items); } }
    @GetMapping("/{tenant}/invited-projects") public ApiResponse<InvitedPage> invitedProjects(JwtAuthenticationToken actor,@PathVariable("tenant") String tenant,
            @RequestParam(required=false) String afterTenant,@RequestParam(required=false) String afterProject,@RequestParam(required=false) UUID afterId,@RequestParam(defaultValue="50") int limit) {
        boolean supplied=afterTenant!=null || afterProject!=null || afterId!=null;
        if(supplied && (afterTenant==null || afterProject==null || afterId==null))throw new IllegalArgumentException("complete invitation cursor required");
        var home=new TenantId(tenant);var context=identities.create(actor,home,UUID.randomUUID().toString());
        var page=invitations.incomingPage(context,home,supplied?new ProjectInvitationCursor(afterTenant,afterProject,afterId):null,limit);
        var found=new LinkedHashMap<ProjectRef,ProjectSummary>();
        for(var invitation:page.items())if(invitation.status()==InvitationStatus.ACCEPTED)try {
            var project=invitation.project();found.putIfAbsent(project,projects.get(projectContexts.forProject(actor,project),project));
        } catch(ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied) { /* revoked or expired since listing */ }
        identities.create(actor,home,UUID.randomUUID().toString());
        return ApiResponse.success(new InvitedPage(List.copyOf(found.values()),page.nextCursor()));
    }
}
