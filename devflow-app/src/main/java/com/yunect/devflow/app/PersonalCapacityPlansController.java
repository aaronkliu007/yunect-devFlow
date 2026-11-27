package com.yunect.devflow.app;
import com.yunect.devflow.capacity.api.ProjectCapacityPlanPort;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/my/capacity/plans")
@ConditionalOnExpression("'${devflow.modules.capacity.enabled:false}' == 'true' && '${devflow.modules.time.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class PersonalCapacityPlansController {
 private static final Logger LOG=LoggerFactory.getLogger(PersonalCapacityPlansController.class);
 private final OidcContextFactory identities;private final ProjectContextFactory contexts;private final TenantMembershipDirectoryPort memberships;private final ProjectDirectoryPort projects;private final ProjectInvitationPort invitations;private final ProjectCapacityPlanPort plans;
 public record Row(ProjectSummary project,BigDecimal plannedHours,long version){}
 public record Result(List<Row> items,boolean incomplete){public Result{items=List.copyOf(items);}}
 public PersonalCapacityPlansController(OidcContextFactory identities,ProjectContextFactory contexts,TenantMembershipDirectoryPort memberships,ProjectDirectoryPort projects,ProjectInvitationPort invitations,ProjectCapacityPlanPort plans){this.identities=identities;this.contexts=contexts;this.memberships=memberships;this.projects=projects;this.invitations=invitations;this.plans=plans;}
 @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth,@RequestParam LocalDate date){
  if(date==null)throw new IllegalArgumentException("date required");var discovery=PersonalProjectDiscovery.discover(auth,identities,memberships,projects,invitations);boolean incomplete=discovery.incomplete();var items=new ArrayList<Row>();
  for(var project:discovery.projects())try{var context=contexts.forProject(auth,project);var summary=projects.get(context,project);var plan=plans.mine(context,project,date);projects.get(contexts.forProject(auth,project),project);if(plan!=null)items.add(new Row(summary,plan.plannedHours(),plan.version()));}catch(RuntimeException failure){incomplete=true;LOG.warn("Personal capacity plan lookup failed: {}",failure.getClass().getSimpleName());}
  for(var iterator=items.iterator();iterator.hasNext();){var item=iterator.next();try{var project=item.project().project();projects.get(contexts.forProject(auth,project),project);}catch(RuntimeException failure){iterator.remove();incomplete=true;}}
  return ApiResponse.success(new Result(items,incomplete));
 }
}
