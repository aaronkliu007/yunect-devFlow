package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.requirement.internal.RequirementLifecycleService;
import com.yunect.devflow.security.api.TenantId;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
import java.util.UUID;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/requirements/{requirementId}/lifecycle")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true'")
public final class RequirementLifecycleController {
 private final ProjectContextFactory contexts;private final RequirementLifecycleService lifecycle;
 public RequirementLifecycleController(ProjectContextFactory contexts,RequirementLifecycleService lifecycle){this.contexts=contexts;this.lifecycle=lifecycle;}
 public record Input(long expectedRequirementVersion,long expectedRevision,UUID requestId,String target,String note){}
 private ProjectRef project(String tenant,String project){return new ProjectRef(new TenantId(tenant),project);}
 @GetMapping public ApiResponse<RequirementLifecycle> get(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId){var p=project(tenantId,projectId);return ApiResponse.success(lifecycle.get(contexts.forProject(auth,p),p,requirementId));}
 @PostMapping public ApiResponse<RequirementLifecycle> change(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId,@RequestBody Input input){var p=project(tenantId,projectId);return ApiResponse.success(lifecycle.change(contexts.forProject(auth,p),p,requirementId,input.expectedRequirementVersion(),input.expectedRevision(),input.requestId(),input.target(),input.note()));}
 @GetMapping("/history") public ApiResponse<RequirementLifecycleHistoryPage> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId,@RequestParam(required=false) Long before,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(lifecycle.history(contexts.forProject(auth,p),p,requirementId,before,limit));}
}
