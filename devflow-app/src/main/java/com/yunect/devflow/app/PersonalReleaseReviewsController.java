package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.release.api.ReleaseAssignmentPort;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/my/release-reviews")
@ConditionalOnExpression("'${devflow.modules.release.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class PersonalReleaseReviewsController {
 private final OidcContextFactory identities;private final ProjectContextFactory contexts;private final TenantMembershipDirectoryPort memberships;private final ProjectDirectoryPort projects;private final ProjectInvitationPort invitations;private final ReleaseAssignmentPort assignments;
 public PersonalReleaseReviewsController(OidcContextFactory identities,ProjectContextFactory contexts,TenantMembershipDirectoryPort memberships,ProjectDirectoryPort projects,ProjectInvitationPort invitations,ReleaseAssignmentPort assignments){this.identities=identities;this.contexts=contexts;this.memberships=memberships;this.projects=projects;this.invitations=invitations;this.assignments=assignments;}
 public record Entry(ProjectSummary project,ReleaseAssignmentPort.Assignment assignment){}
 public record Result(List<Entry> items,boolean incomplete){public Result{items=List.copyOf(items);}}
 @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth){var discovery=PersonalProjectDiscovery.discover(auth,identities,memberships,projects,invitations);var rows=new ArrayList<Entry>();boolean incomplete=discovery.incomplete();for(var project:discovery.projects())try{var actor=contexts.forProject(auth,project);var info=projects.get(actor,project);var page=assignments.mine(actor,project,null,100);projects.get(contexts.forProject(auth,project),project);if(page.next()!=null)incomplete=true;for(var entry:page.items()){if(rows.size()>=2000){incomplete=true;break;}rows.add(new Entry(info,entry));}if(rows.size()>=2000){incomplete=true;break;}}catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){}catch(RuntimeException failure){incomplete=true;}return ApiResponse.success(new Result(rows,incomplete));}
}
