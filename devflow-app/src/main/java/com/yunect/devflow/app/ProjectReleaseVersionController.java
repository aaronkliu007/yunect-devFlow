package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.JdbcProjectReleaseVersion;
import com.yunect.devflow.security.api.TenantId;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/versions")
@ConditionalOnProperty(prefix="devflow.project.api",name="enabled",havingValue="true")
public final class ProjectReleaseVersionController {
 private final ProjectContextFactory contexts;private final JdbcProjectReleaseVersion versions;
 public ProjectReleaseVersionController(ProjectContextFactory contexts,JdbcProjectReleaseVersion versions){this.contexts=contexts;this.versions=versions;}
 private ProjectRef project(String tenant,String id){return new ProjectRef(new TenantId(tenant),id);}
 public record CreateInput(UUID id,String name,LocalDate plannedDate){}
 public record EditInput(UUID requestId,long expectedRevision,String name,LocalDate plannedDate){}
 public record TransitionInput(UUID requestId,long expectedRevision,String target){}
 @PostMapping public ApiResponse<ProjectReleaseVersion> create(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody CreateInput input){var p=project(tenantId,projectId);return ApiResponse.success(versions.create(contexts.forProject(auth,p),p,input.id(),input.name(),input.plannedDate()));}
 @PutMapping("/{id}") public ApiResponse<ProjectReleaseVersion> edit(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody EditInput input){var p=project(tenantId,projectId);return ApiResponse.success(versions.revise(contexts.forProject(auth,p),p,id,input.expectedRevision(),input.requestId(),input.name(),input.plannedDate()));}
 @PostMapping("/{id}/transition") public ApiResponse<ProjectReleaseVersion> transition(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody TransitionInput input){var p=project(tenantId,projectId);return ApiResponse.success(versions.transition(contexts.forProject(auth,p),p,id,input.expectedRevision(),input.requestId(),input.target()));}
 @GetMapping public ApiResponse<ProjectReleaseVersionPage> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(versions.list(contexts.forProject(auth,p),p,after,limit));}
 @GetMapping("/{id}") public ApiResponse<ProjectReleaseVersion> get(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id){var p=project(tenantId,projectId);return ApiResponse.success(versions.get(contexts.forProject(auth,p),p,id));}
 @GetMapping("/{id}/history") public ApiResponse<ProjectReleaseVersionHistoryPage> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestParam(required=false) Long before,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(versions.history(contexts.forProject(auth,p),p,id,before,limit));}
}
