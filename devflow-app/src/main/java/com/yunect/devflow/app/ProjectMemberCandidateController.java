package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.tenant.api.TenantMemberCandidates;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.tenant.api.TenantMembershipPort;
import com.yunect.devflow.tenant.api.TenantMemberCandidate;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.local.LocalAccountStore;
import org.springframework.beans.factory.annotation.Autowired;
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
    private LocalAccountStore localAccounts;
    private TenantMembershipPort memberships;
    @Autowired(required=false) void localDirectory(LocalAccountStore accounts,TenantMembershipPort memberships){this.localAccounts=accounts;this.memberships=memberships;}
    public ProjectMemberCandidateController(ProjectContextFactory contexts,ProjectAccessPort access,TenantMembershipDirectoryPort directory) { this.contexts=contexts;this.access=access;this.directory=directory; }
    @GetMapping public ApiResponse<TenantMemberCandidates> search(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam String query) {
        var tenant=new TenantId(tenantId);var project=new ProjectRef(tenant,projectId);var context=contexts.forProject(auth,project);
        authorize(context,project);var found=directory.searchMembers(context,tenant,query);
        if(localAccounts==null || memberships==null){authorize(context,project);return ApiResponse.success(found);}
        var merged=new java.util.LinkedHashMap<String,TenantMemberCandidate>();
        found.items().forEach(item->merged.put(item.issuer()+"\0"+item.subject(),item));
        var local=localAccounts.search(query);
        for(var account:local){var subject=new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,account.id().toString(),true);
            if(memberships.isAllowed(subject,tenant))merged.put(subject.issuer()+"\0"+subject.subject(),new TenantMemberCandidate(subject.issuer(),subject.subject(),account.displayName()));}
        authorize(context,project);var items=java.util.List.copyOf(merged.values());
        return ApiResponse.success(new TenantMemberCandidates(items.subList(0,Math.min(50,items.size())),found.incomplete() || local.size()>100 || items.size()>50));
    }
    private void authorize(com.yunect.devflow.security.api.TrustedRequestContext context,ProjectRef project) {
        access.requireAccess(context,project,ProjectAction.VIEW);access.requireAccess(context,project,ProjectAction.MANAGE_PROJECT);
    }
}
