package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.test.api.TestCaseSearchPort;
import com.yunect.devflow.workitem.api.*;
import java.util.*;
import org.slf4j.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/my/search")
@ConditionalOnExpression("'${devflow.project.api.enabled:false}' == 'true' && ('${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.work-item.api.enabled:false}' == 'true' || '${devflow.modules.test-management.enabled:false}' == 'true')")
public final class PersonalSearchController {
 private static final Logger LOG=LoggerFactory.getLogger(PersonalSearchController.class);private static final int LIMIT=10;
 private final OidcContextFactory identities;private final ProjectContextFactory contexts;private final TenantMembershipDirectoryPort memberships;private final ProjectDirectoryPort projects;private final ProjectInvitationPort invitations;private final Optional<RequirementReadPort> requirements;private final Optional<WorkItemQueryService> work;private final Optional<TestCaseSearchPort> cases;private final boolean requirementEnabled,workEnabled,testEnabled;
 public PersonalSearchController(OidcContextFactory identities,ProjectContextFactory contexts,TenantMembershipDirectoryPort memberships,ProjectDirectoryPort projects,ProjectInvitationPort invitations,Optional<RequirementReadPort> requirements,Optional<WorkItemQueryService> work,Optional<TestCaseSearchPort> cases,@Value("${devflow.requirement.api.enabled:false}") boolean requirementEnabled,@Value("${devflow.work-item.api.enabled:false}") boolean workEnabled,@Value("${devflow.modules.test-management.enabled:false}") boolean testEnabled){this.requirementEnabled=requirementEnabled;this.workEnabled=workEnabled;this.testEnabled=testEnabled;this.cases=cases;this.identities=identities;this.contexts=contexts;this.memberships=memberships;this.projects=projects;this.invitations=invitations;this.requirements=requirements;this.work=work;}
 public record Hit(UUID id,String title,String type,String status,long version) {}
 public record Group(ProjectSummary project,String kind,List<Hit> items,String nextCursor){public Group{items=List.copyOf(items);}}
 public record Result(List<Group> groups,boolean incomplete){public Result{groups=List.copyOf(groups);}}
 private static String query(String keyword){if(keyword==null || keyword.isBlank() || keyword.strip().length()>120)throw new IllegalArgumentException("keyword required");return keyword.strip();}
 private Group queryGroup(TrustedRequestContext context,ProjectSummary summary,String kind,String keyword,String cursor){var project=summary.project();if("REQUIREMENT".equals(kind) && requirementEnabled){var api=requirements.orElseThrow(()->new IllegalArgumentException("module unavailable"));var page=api.searchPage(context,project,cursor,LIMIT,keyword);return new Group(summary,kind,page.items().stream().map(x->new Hit(x.id(),x.title(),"REQUIREMENT",null,x.version())).toList(),page.nextCursor());}if("WORK_ITEM".equals(kind) && workEnabled){var api=work.orElseThrow(()->new IllegalArgumentException("module unavailable"));var page=api.searchWorkItems(context,project,new WorkItemFilter(null,null,null,null,keyword),cursor==null?null:UUID.fromString(cursor),LIMIT);return new Group(summary,kind,page.items().stream().map(x->new Hit(x.id().value(),x.title(),x.type().name(),x.status().name(),x.version())).toList(),page.nextCursor()==null?null:page.nextCursor().toString());}if("TEST_CASE".equals(kind) && testEnabled){var api=cases.orElseThrow(()->new IllegalArgumentException("module unavailable"));var page=api.searchCases(context,project,cursor==null?null:UUID.fromString(cursor),LIMIT,keyword);return new Group(summary,kind,page.items().stream().map(x->new Hit(x.id(),x.title(),"TEST_CASE",null,x.version())).toList(),page.nextCursor()==null?null:page.nextCursor().toString());}throw new IllegalArgumentException("invalid type");}
 Result search(JwtAuthenticationToken auth,String keyword){String value=query(keyword);var discovery=PersonalProjectDiscovery.discover(auth,identities,memberships,projects,invitations);var result=new ArrayList<Group>();boolean incomplete=discovery.incomplete() || (requirementEnabled && requirements.isEmpty()) || (workEnabled && work.isEmpty()) || (testEnabled && cases.isEmpty());for(var ref:discovery.projects()){try{var context=contexts.forProject(auth,ref);var summary=projects.get(context,ref);var current=new ArrayList<Group>();for(String kind:List.of("REQUIREMENT","WORK_ITEM","TEST_CASE")){if((kind.equals("REQUIREMENT") && (!requirementEnabled || requirements.isEmpty())) || (kind.equals("WORK_ITEM") && (!workEnabled || work.isEmpty())) || (kind.equals("TEST_CASE") && (!testEnabled || cases.isEmpty())))continue;try{var group=queryGroup(context,summary,kind,value,null);if(!group.items().isEmpty())current.add(group);}catch(RuntimeException failure){incomplete=true;LOG.warn("Personal search source failed: {}",failure.getClass().getSimpleName());}}projects.get(contexts.forProject(auth,ref),ref);result.addAll(current);}catch(RuntimeException failure){incomplete=true;LOG.warn("Personal search project failed: {}",failure.getClass().getSimpleName());}}return new Result(result,incomplete);}
 @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth,@RequestParam String keyword){return ApiResponse.success(search(auth,keyword));}
 Group page(JwtAuthenticationToken auth,String tenant,String project,String kind,String keyword,String cursor){identities.authenticatedSubject(auth);var ref=new ProjectRef(new TenantId(tenant),project);var context=contexts.forProject(auth,ref);var summary=projects.get(context,ref);var result=queryGroup(context,summary,kind,query(keyword),cursor);projects.get(contexts.forProject(auth,ref),ref);return result;}
 @GetMapping("/project") public ApiResponse<Group> pageApi(JwtAuthenticationToken auth,@RequestParam String tenant,@RequestParam String project,@RequestParam String kind,@RequestParam String keyword,@RequestParam(required=false) String cursor){return ApiResponse.success(page(auth,tenant,project,kind,keyword,cursor));}
}
