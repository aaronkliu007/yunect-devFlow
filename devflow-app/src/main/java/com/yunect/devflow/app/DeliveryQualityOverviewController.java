package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.test.internal.TestManagementService;
import java.time.LocalDate;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/delivery/test-executions")
@ConditionalOnExpression("'${devflow.project.api.enabled:false}' == 'true' && '${devflow.modules.test-management.enabled:false}' == 'true'")
public final class DeliveryQualityOverviewController {
 private final OidcContextFactory identities;private final ProjectContextFactory contexts;private final TenantMembershipDirectoryPort memberships;private final ProjectDirectoryPort projects;private final ProjectInvitationPort invitations;private final ProjectAccessPort access;private final TestManagementService tests;
 public DeliveryQualityOverviewController(OidcContextFactory identities,ProjectContextFactory contexts,TenantMembershipDirectoryPort memberships,ProjectDirectoryPort projects,ProjectInvitationPort invitations,ProjectAccessPort access,TestManagementService tests){this.identities=identities;this.contexts=contexts;this.memberships=memberships;this.projects=projects;this.invitations=invitations;this.access=access;this.tests=tests;}
 public record Entry(ProjectSummary project,Map<String,Long> counts){public Entry{counts=Map.copyOf(counts);}}
 public record Result(List<Entry> items,boolean incomplete,LocalDate from,LocalDate to){public Result{items=List.copyOf(items);}}
 @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth,@RequestParam(required=false) LocalDate from,@RequestParam(required=false) LocalDate to){if((from!=null && (from.getYear()<1000 || from.getYear()>9998))||(to!=null && (to.getYear()<1000 || to.getYear()>9998))||(from!=null && to!=null && from.isAfter(to)))throw new IllegalArgumentException("invalid date range");var discovery=PersonalProjectDiscovery.discover(auth,identities,memberships,projects,invitations);var found=new ArrayList<Entry>();boolean incomplete=discovery.incomplete();for(var project:discovery.projects())try{var actor=contexts.forProject(auth,project);access.requireAccess(actor,project,ProjectAction.VIEW);var info=projects.get(actor,project);var counts=tests.executionCounts(actor,project,from,to);access.requireAccess(actor,project,ProjectAction.VIEW);found.add(new Entry(info,counts));}catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){}catch(RuntimeException failure){incomplete=true;}return ApiResponse.success(new Result(found,incomplete,from,to));}
 @ExceptionHandler(IllegalArgumentException.class) public org.springframework.http.ResponseEntity<Void> invalid(){return org.springframework.http.ResponseEntity.badRequest().build();}
}
