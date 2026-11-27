package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import org.slf4j.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
import java.util.*;
@RestController
@RequestMapping("/api/v1/my/requirement-acceptances")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class PersonalRequirementAcceptanceController {
 private static final Logger LOG=LoggerFactory.getLogger(PersonalRequirementAcceptanceController.class);private static final int MAX_PAGES=20,PAGE_SIZE=100,MAX_ITEMS=10000;
 private final OidcContextFactory identities;private final ProjectContextFactory contexts;private final TenantMembershipDirectoryPort memberships;private final ProjectDirectoryPort projects;private final ProjectInvitationPort invitations;private final ProjectSubjectEligibilityPort eligibility;private final RequirementAcceptanceOwnerPort owners;
 public PersonalRequirementAcceptanceController(OidcContextFactory identities,ProjectContextFactory contexts,TenantMembershipDirectoryPort memberships,ProjectDirectoryPort projects,ProjectInvitationPort invitations,ProjectSubjectEligibilityPort eligibility,RequirementAcceptanceOwnerPort owners){this.identities=identities;this.contexts=contexts;this.memberships=memberships;this.projects=projects;this.invitations=invitations;this.eligibility=eligibility;this.owners=owners;}
 private RequirementReadPort requirementNumbers;
 @org.springframework.beans.factory.annotation.Autowired(required=false) void setRequirementNumbers(RequirementReadPort service){this.requirementNumbers=service;}
 public record Entry(ProjectSummary project,RequirementAcceptanceWorkPage.Item requirement,Long publicNumber){public Entry(ProjectSummary project,RequirementAcceptanceWorkPage.Item requirement){this(project,requirement,null);}}
 public record Result(List<Entry> items,boolean incomplete){public Result{items=List.copyOf(items);}}
 @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth){
  var actor=identities.authenticatedSubject(auth);if(!actor.issuer().equals(actor.issuer().strip()) || !actor.subject().equals(actor.subject().strip()))throw new SecurityException("identity cannot be normalized");var discovery=PersonalProjectDiscovery.discover(auth,identities,memberships,projects,invitations);boolean incomplete=discovery.incomplete();var result=new ArrayList<Entry>();
  for(var project:discovery.projects())try{if(!eligibility.canPerform(actor,project,ProjectAction.EDIT_REQUIREMENT))continue;var context=contexts.forProject(auth,project);var summary=projects.get(context,project);var pending=new ArrayList<RequirementAcceptanceWorkPage.Item>();UUID cursor=null;for(int page=0;page<MAX_PAGES;page++){var response=owners.mine(context,project,cursor,PAGE_SIZE);pending.addAll(response.items());if(response.nextCursor()==null)break;if(Objects.equals(cursor,response.nextCursor()) || page==MAX_PAGES-1){incomplete=true;break;}cursor=response.nextCursor();}var numbers=new HashMap<UUID,Long>();if(requirementNumbers!=null){try{var ids=pending.stream().map(RequirementAcceptanceWorkPage.Item::id).distinct().toList();for(int start=0;start<ids.size();start+=100)numbers.putAll(requirementNumbers.publicNumbers(context,project,ids.subList(start,Math.min(start+100,ids.size()))));}catch(ProjectAccessDeniedException | com.yunect.devflow.security.api.TenantAccessDeniedException | SecurityException denied){throw denied;}catch(RuntimeException failure){numbers.clear();incomplete=true;LOG.warn("Requirement acceptance numbers unavailable: {}",failure.getClass().getSimpleName());}}projects.get(contexts.forProject(auth,project),project);if(!eligibility.canPerform(actor,project,ProjectAction.EDIT_REQUIREMENT)){incomplete=true;continue;}for(var item:pending){if(result.size()>=MAX_ITEMS){incomplete=true;break;}result.add(new Entry(summary,item,numbers.get(item.id())));}if(result.size()>=MAX_ITEMS){incomplete=true;break;}}catch(RuntimeException e){LOG.warn("Personal acceptance project read failed: {}",e.getClass().getSimpleName());incomplete=true;}
  return ApiResponse.success(new Result(result,incomplete));
 }
}
