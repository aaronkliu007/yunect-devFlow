package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.requirement.internal.RequirementLifecycleService;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/delivery/requirements")
@ConditionalOnExpression("'${devflow.project.api.enabled:false}' == 'true' && '${devflow.requirement.api.enabled:false}' == 'true'")
public final class DeliveryRequirementOverviewController {
 private final OidcContextFactory identities;private final ProjectContextFactory contexts;private final TenantMembershipDirectoryPort memberships;private final ProjectDirectoryPort projects;private final ProjectInvitationPort invitations;private final ProjectAccessPort access;private final RequirementLifecycleService requirements;
 public DeliveryRequirementOverviewController(OidcContextFactory identities,ProjectContextFactory contexts,TenantMembershipDirectoryPort memberships,ProjectDirectoryPort projects,ProjectInvitationPort invitations,ProjectAccessPort access,RequirementLifecycleService requirements){this.identities=identities;this.contexts=contexts;this.memberships=memberships;this.projects=projects;this.invitations=invitations;this.access=access;this.requirements=requirements;}
 public record Entry(ProjectSummary project,Map<String,Long> counts){public Entry{counts=Map.copyOf(counts);}}
 public record Result(List<Entry> items,boolean incomplete){public Result{items=List.copyOf(items);}}
 @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth){var discovery=PersonalProjectDiscovery.discover(auth,identities,memberships,projects,invitations);var found=new ArrayList<Entry>();boolean incomplete=discovery.incomplete();for(var project:discovery.projects())try{var actor=contexts.forProject(auth,project);access.requireAccess(actor,project,ProjectAction.VIEW);var info=projects.get(actor,project);var counts=requirements.statusCounts(actor,project);access.requireAccess(actor,project,ProjectAction.VIEW);found.add(new Entry(info,counts));}catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){}catch(RuntimeException failure){incomplete=true;}return ApiResponse.success(new Result(found,incomplete));}
 @ExceptionHandler(IllegalArgumentException.class) public org.springframework.http.ResponseEntity<Void> invalid(){return org.springframework.http.ResponseEntity.badRequest().build();}
}
