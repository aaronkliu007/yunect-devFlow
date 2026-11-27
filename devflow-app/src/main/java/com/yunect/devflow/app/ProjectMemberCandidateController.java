package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.tenant.api.TenantMemberCandidates;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/member-candidates")
@ConditionalOnProperty(prefix="devflow.project.api",name="enabled",havingValue="true")
public final class ProjectMemberCandidateController {
    private final ProjectContextFactory contexts;
    private final ProjectAccessPort access;
    private final TenantMembershipDirectoryPort directory;
    public ProjectMemberCandidateController(ProjectContextFactory contexts,ProjectAccessPort access,TenantMembershipDirectoryPort directory) { this.contexts=contexts;this.access=access;this.directory=directory; }
    @GetMapping public ApiResponse<TenantMemberCandidates> search(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam String query) {
        var tenant=new TenantId(tenantId);var project=new ProjectRef(tenant,projectId);var context=contexts.forProject(auth,project);
        authorize(context,project);var found=directory.searchMembers(context,tenant,query);authorize(context,project);
        return ApiResponse.success(found);
    }
    private void authorize(com.yunect.devflow.security.api.TrustedRequestContext context,ProjectRef project) {
        access.requireAccess(context,project,ProjectAction.VIEW);access.requireAccess(context,project,ProjectAction.MANAGE_PROJECT);
    }
}
