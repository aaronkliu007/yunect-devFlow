package com.yunect.devflow.app;

import com.yunect.devflow.personal.api.RecentProjectsPort;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/my/recent-projects")
@ConditionalOnExpression("'${devflow.project.api.enabled:false}' == 'true' && '${devflow.modules.personal-workbench.enabled:false}' == 'true'")
public final class RecentProjectsController {
 private static final Logger LOG=LoggerFactory.getLogger(RecentProjectsController.class);
 private final OidcContextFactory identities; private final ProjectContextFactory contexts; private final ProjectDirectoryPort projects; private final RecentProjectsPort recent;
 public RecentProjectsController(OidcContextFactory identities,ProjectContextFactory contexts,ProjectDirectoryPort projects,RecentProjectsPort recent){this.identities=identities;this.contexts=contexts;this.projects=projects;this.recent=recent;}
 public record Input(String tenant,String project) {}
 public record Result(List<ProjectSummary> items,boolean incomplete){public Result{items=List.copyOf(items);}}
 @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth){
  var result=new ArrayList<ProjectSummary>();boolean incomplete=false;
  for(var key:recent.list(identities.authenticatedSubject(auth))){try{var project=new ProjectRef(new TenantId(key.tenant()),key.project());result.add(projects.get(contexts.forProject(auth,project),project));}
   catch(ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied){ /* 不返回已撤权项目 */ }
   catch(RuntimeException failure){incomplete=true;LOG.warn("Recent project lookup failed: {}",failure.getClass().getSimpleName());}}
  var verified=new ArrayList<ProjectSummary>();
  for(var item:result){try{var project=item.project();verified.add(projects.get(contexts.forProject(auth,project),project));}
   catch(ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied){ /* 授权可能在汇总期间发生变化 */ }
   catch(RuntimeException failure){incomplete=true;LOG.warn("Recent project recheck failed: {}",failure.getClass().getSimpleName());}}
  return ApiResponse.success(new Result(verified,incomplete));
 }
 @PostMapping public ApiResponse<Boolean> visit(JwtAuthenticationToken auth,@RequestBody Input input){
  if(input==null)throw new IllegalArgumentException("project required");var project=new ProjectRef(new TenantId(input.tenant()),input.project());projects.get(contexts.forProject(auth,project),project);recent.visit(identities.authenticatedSubject(auth),input.tenant(),input.project());return ApiResponse.success(true);
 }
 @DeleteMapping public ApiResponse<Boolean> remove(JwtAuthenticationToken auth,@RequestParam String tenant,@RequestParam String project){recent.remove(identities.authenticatedSubject(auth),tenant,project);return ApiResponse.success(true);}
}
