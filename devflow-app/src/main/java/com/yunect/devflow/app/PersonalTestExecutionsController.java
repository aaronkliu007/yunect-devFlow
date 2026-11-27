package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.test.api.PersonalTestExecutionPort;
import com.yunect.devflow.test.api.TestCaseSearchPort;
import java.util.*;
import org.slf4j.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/my/test-executions")
@ConditionalOnExpression("'${devflow.project.api.enabled:false}' == 'true' && '${devflow.modules.test-management.enabled:false}' == 'true'")
public final class PersonalTestExecutionsController {
 private static final Logger LOG=LoggerFactory.getLogger(PersonalTestExecutionsController.class);
 private final OidcContextFactory identities;private final ProjectContextFactory contexts;private final TenantMembershipDirectoryPort memberships;private final ProjectDirectoryPort projects;private final ProjectInvitationPort invitations;private final PersonalTestExecutionPort tests;
 public PersonalTestExecutionsController(OidcContextFactory identities,ProjectContextFactory contexts,TenantMembershipDirectoryPort memberships,ProjectDirectoryPort projects,ProjectInvitationPort invitations,PersonalTestExecutionPort tests){this.identities=identities;this.contexts=contexts;this.memberships=memberships;this.projects=projects;this.invitations=invitations;this.tests=tests;}
 private TestCaseSearchPort caseNumbers;
 @org.springframework.beans.factory.annotation.Autowired(required=false) void setCaseNumbers(TestCaseSearchPort service){this.caseNumbers=service;}
 public record Entry(ProjectSummary project,PersonalTestExecutionPort.Entry execution,Long caseNumber){}
 public record Result(List<Entry> items,boolean incomplete){public Result{items=List.copyOf(items);}}
 public record ProjectPage(List<Entry> items,String nextCursor,boolean numbersIncomplete){public ProjectPage{items=List.copyOf(items);}}
 ProjectPage projectPage(JwtAuthenticationToken auth,String tenant,String project,String before){
  return projectPage(auth,tenant,project,before,"ALL");
 }
 ProjectPage projectPage(JwtAuthenticationToken auth,String tenant,String project,String before,String result){
  return projectPage(auth,tenant,project,before,result,"");
 }
 ProjectPage projectPage(JwtAuthenticationToken auth,String tenant,String project,String before,String result,String keyword){
  if(tenant==null||project==null||tenant.isBlank()||project.isBlank()||tenant.length()>128||project.length()>128||!tenant.equals(tenant.strip())||!project.equals(project.strip()))throw new IllegalArgumentException("invalid project");
  var ref=new ProjectRef(new com.yunect.devflow.security.api.TenantId(tenant),project);var ctx=contexts.forProject(auth,ref);var summary=projects.get(ctx,ref);var page=keyword!=null&&!keyword.isBlank()?tests.myExecutionsPage(ctx,ref,before,50,result,keyword):"ALL".equals(result)?tests.myExecutionsPage(ctx,ref,before,50):tests.myExecutionsPage(ctx,ref,before,50,result);var numbers=new HashMap<UUID,Long>();boolean missing=false;
  if(!page.items().isEmpty()){if(caseNumbers==null)missing=true;else try{var ids=page.items().stream().map(PersonalTestExecutionPort.Entry::caseId).distinct().toList();var values=caseNumbers.publicNumbers(ctx,ref,ids);if(values==null)throw new IllegalStateException("numbers unavailable");numbers.putAll(values);missing=!numbers.keySet().containsAll(ids);}catch(ProjectAccessDeniedException | com.yunect.devflow.security.api.TenantAccessDeniedException | SecurityException denied){throw denied;}catch(RuntimeException failure){missing=true;LOG.warn("Personal execution numbers unavailable: {}",failure.getClass().getSimpleName());}}
  projects.get(contexts.forProject(auth,ref),ref);return new ProjectPage(page.items().stream().map(row->new Entry(summary,row,numbers.get(row.caseId()))).toList(),page.nextCursor(),missing);
 }
 @GetMapping("/project") public ApiResponse<ProjectPage> project(@RequestParam String tenant,@RequestParam String project,@RequestParam(required=false) String before,@RequestParam(defaultValue="ALL") String result,@RequestParam(defaultValue="") String keyword,JwtAuthenticationToken auth){return ApiResponse.success(projectPage(auth,tenant,project,before,result,keyword));}
 Result collect(JwtAuthenticationToken auth){
  var discovery=PersonalProjectDiscovery.discover(auth,identities,memberships,projects,invitations);var result=new ArrayList<Entry>();boolean incomplete=discovery.incomplete();
  for(var project:discovery.projects())try{var ctx=contexts.forProject(auth,project);var summary=projects.get(ctx,project);var page=tests.recentOwnExecutions(ctx,project,100);var numbers=new HashMap<UUID,Long>();if(caseNumbers!=null && !page.items().isEmpty()){try{var ids=page.items().stream().map(PersonalTestExecutionPort.Entry::caseId).distinct().toList();numbers.putAll(caseNumbers.publicNumbers(ctx,project,ids));}catch(ProjectAccessDeniedException | com.yunect.devflow.security.api.TenantAccessDeniedException | SecurityException denied){throw denied;}catch(RuntimeException failure){incomplete=true;LOG.warn("Personal test execution numbers unavailable: {}",failure.getClass().getSimpleName());}}projects.get(contexts.forProject(auth,project),project);if(page.hasMore())incomplete=true;for(var row:page.items()){if(result.size()>=2000){incomplete=true;break;}result.add(new Entry(summary,row,numbers.get(row.caseId())));}if(result.size()>=2000){incomplete=true;break;}}catch(RuntimeException e){incomplete=true;LOG.warn("Personal test execution project unavailable: {}",e.getClass().getSimpleName());}
  var revoked=new HashSet<ProjectRef>();for(var project:result.stream().map(x->x.project().project()).distinct().toList())try{projects.get(contexts.forProject(auth,project),project);}catch(RuntimeException failure){revoked.add(project);incomplete=true;}result.removeIf(x->revoked.contains(x.project().project()));result.sort(Comparator.comparing((Entry x)->x.execution().executedAt()).reversed().thenComparing(x->x.execution().id()));return new Result(result,incomplete);
 }
 @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth){return ApiResponse.success(collect(auth));}
}
