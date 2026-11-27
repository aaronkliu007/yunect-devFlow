package com.yunect.devflow.app;
import com.yunect.devflow.code.api.ProjectRepositoryPort;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/repositories")
@ConditionalOnExpression("'${devflow.modules.code-reference.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class ProjectRepositoryController {
 private final ProjectContextFactory contexts;private final ProjectRepositoryPort repositories;
 public ProjectRepositoryController(ProjectContextFactory contexts,ProjectRepositoryPort repositories){this.contexts=contexts;this.repositories=repositories;}
 public record Input(UUID id,String name,String url){} public record ArchiveInput(UUID requestId){}
 @GetMapping public ApiResponse<ProjectRepositoryPort.Page> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId){var p=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(repositories.list(contexts.forProject(auth,p),p));}
 @GetMapping("/page") public ApiResponse<ProjectRepositoryPort.SearchPage> page(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit,@RequestParam(defaultValue="") String keyword){var p=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(repositories.page(contexts.forProject(auth,p),p,after,limit,keyword));}
 @GetMapping("/history") public ApiResponse<ProjectRepositoryPort.SearchPage> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit,@RequestParam(defaultValue="") String keyword){var p=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(repositories.history(contexts.forProject(auth,p),p,after,limit,keyword));}
 @PostMapping public ApiResponse<ProjectRepositoryPort.Repository> add(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody Input input){if(input==null)throw new IllegalArgumentException("input required");var p=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(repositories.add(contexts.forProject(auth,p),p,input.id(),input.name(),input.url()));}
 @PostMapping("/{id}/archive") public ApiResponse<ProjectRepositoryPort.Repository> archive(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody ArchiveInput input){if(input==null)throw new IllegalArgumentException("input required");var p=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(repositories.archive(contexts.forProject(auth,p),p,id,input.requestId()));}
}
