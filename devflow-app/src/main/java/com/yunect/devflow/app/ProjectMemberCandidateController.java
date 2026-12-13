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
        var exact=localAccounts.findByUsername(query.strip());exact.ifPresent(id->{var subject=new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,id.toString(),true);if(memberships.isAllowed(subject,tenant)){var label=localAccounts.displayNames(java.util.List.of(id)).get(id);if(label!=null)merged.put(subject.issuer()+"\0"+subject.subject(),new TenantMemberCandidate(subject.issuer(),subject.subject(),label));}});
        found.items().forEach(item->merged.putIfAbsent(item.issuer()+"\0"+item.subject(),item));
        String after=null,needle=query.strip().toLowerCase(java.util.Locale.ROOT);boolean localIncomplete=false;var seen=new java.util.HashSet<String>();
        for(int pageNo=0;pageNo<5;pageNo++){
            var page=directory.activeSubjects(context,tenant,LocalSecurityConfiguration.LOCAL_ISSUER,after,100);if(page==null){localIncomplete=true;break;}
            var ids=page.subjects().stream().map(subject->{try{return java.util.UUID.fromString(subject);}catch(IllegalArgumentException invalid){return null;}}).filter(java.util.Objects::nonNull).toList();
            var logins=localAccounts.names(ids);var names=localAccounts.displayNames(ids);
            for(var id:ids){var login=logins.get(id);var label=names.get(id);if(login==null||label==null||!login.toLowerCase(java.util.Locale.ROOT).contains(needle)&&!label.toLowerCase(java.util.Locale.ROOT).contains(needle))continue;var subject=new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,id.toString(),true);if(memberships.isAllowed(subject,tenant))merged.putIfAbsent(subject.issuer()+"\0"+subject.subject(),new TenantMemberCandidate(subject.issuer(),subject.subject(),label));}
            var next=page.nextSubject();if(next==null)break;if(!seen.add(next)||java.util.Objects.equals(after,next))throw new IllegalStateException("invalid member cursor");after=next;if(pageNo==4)localIncomplete=true;
        }
        authorize(context,project);var items=java.util.List.copyOf(merged.values());
        return ApiResponse.success(new TenantMemberCandidates(items.subList(0,Math.min(50,items.size())),found.incomplete() || localIncomplete || items.size()>50));
    }
    private void authorize(com.yunect.devflow.security.api.TrustedRequestContext context,ProjectRef project) {
        access.requireAccess(context,project,ProjectAction.VIEW);access.requireAccess(context,project,ProjectAction.MANAGE_PROJECT);
    }
}
