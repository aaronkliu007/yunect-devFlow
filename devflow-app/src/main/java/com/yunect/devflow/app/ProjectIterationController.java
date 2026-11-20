package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TenantId;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/iterations")
@ConditionalOnProperty(prefix="devflow.project.api",name="enabled",havingValue="true")
public final class ProjectIterationController {
 private final ProjectContextFactory contexts;private final ProjectIterationService iterations;
 public ProjectIterationController(ProjectContextFactory contexts,ProjectIterationService iterations){this.contexts=contexts;this.iterations=iterations;}
 private ProjectRef project(String tenant,String id){return new ProjectRef(new TenantId(tenant),id);}
 public record CreateInput(UUID id,String name,LocalDate startDate,LocalDate endDate){}
 public record EditInput(UUID requestId,long expectedRevision,String name,LocalDate startDate,LocalDate endDate){}
 public record TransitionInput(UUID requestId,long expectedRevision,String target){}
 @PostMapping public ApiResponse<ProjectIteration> create(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody CreateInput input){var p=project(tenantId,projectId);return ApiResponse.success(iterations.create(contexts.forProject(auth,p),p,input.id(),input.name(),input.startDate(),input.endDate()));}
 @PutMapping("/{id}") public ApiResponse<ProjectIteration> revise(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody EditInput input){var p=project(tenantId,projectId);return ApiResponse.success(iterations.revise(contexts.forProject(auth,p),p,id,input.expectedRevision(),input.requestId(),input.name(),input.startDate(),input.endDate()));}
 @PostMapping("/{id}/transition") public ApiResponse<ProjectIteration> transition(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody TransitionInput input){var p=project(tenantId,projectId);return ApiResponse.success(iterations.transition(contexts.forProject(auth,p),p,id,input.expectedRevision(),input.requestId(),input.target()));}
 @GetMapping public ApiResponse<ProjectIterationPage> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(iterations.list(contexts.forProject(auth,p),p,after,limit));}
 @GetMapping("/{id}") public ApiResponse<ProjectIteration> get(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id){var p=project(tenantId,projectId);return ApiResponse.success(iterations.get(contexts.forProject(auth,p),p,id));}
 @GetMapping("/{id}/history") public ApiResponse<ProjectIterationHistory> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestParam(required=false) Long before,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(iterations.history(contexts.forProject(auth,p),p,id,before,limit));}
}
