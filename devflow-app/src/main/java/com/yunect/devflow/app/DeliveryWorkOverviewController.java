package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.workitem.api.*;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/delivery/work-items")
@ConditionalOnExpression("'${devflow.project.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
public final class DeliveryWorkOverviewController {
 private final OidcContextFactory identities;private final ProjectContextFactory contexts;private final TenantMembershipDirectoryPort memberships;private final ProjectDirectoryPort projects;private final ProjectInvitationPort invitations;private final ProjectAccessPort access;private final WorkItemQueryService work;
 public DeliveryWorkOverviewController(OidcContextFactory identities,ProjectContextFactory contexts,TenantMembershipDirectoryPort memberships,ProjectDirectoryPort projects,ProjectInvitationPort invitations,ProjectAccessPort access,WorkItemQueryService work){this.identities=identities;this.contexts=contexts;this.memberships=memberships;this.projects=projects;this.invitations=invitations;this.access=access;this.work=work;}
 public record Entry(ProjectSummary project,List<WorkItemStatusSummaryEntry> summary,Long unassigned){public Entry{summary=List.copyOf(summary);}}
 public record Result(List<Entry> items,boolean incomplete){public Result{items=List.copyOf(items);}}
 @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth){var discovery=PersonalProjectDiscovery.discover(auth,identities,memberships,projects,invitations);var found=new ArrayList<Entry>();boolean incomplete=discovery.incomplete();for(var project:discovery.projects())try{var actor=contexts.forProject(auth,project);access.requireAccess(actor,project,ProjectAction.VIEW);var info=projects.get(actor,project);var summary=work.statusSummaryV2(actor,project);Long unassigned;try{unassigned=work.unassignedUnfinishedCount(actor,project);}catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){throw denied;}catch(RuntimeException unavailable){unassigned=null;incomplete=true;}access.requireAccess(actor,project,ProjectAction.VIEW);found.add(new Entry(info,summary,unassigned));}catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){}catch(RuntimeException failure){incomplete=true;}return ApiResponse.success(new Result(found,incomplete));}
}
