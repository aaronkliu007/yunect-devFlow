package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.requirement.internal.RequirementTargetVersionService;
import com.yunect.devflow.security.api.TenantId;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
import java.util.UUID;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/requirements/{requirementId}/target-version")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class RequirementTargetVersionController {
 private final ProjectContextFactory contexts;private final RequirementTargetVersionService targets;
 public RequirementTargetVersionController(ProjectContextFactory contexts,RequirementTargetVersionService targets){this.contexts=contexts;this.targets=targets;}
 private ProjectRef project(String tenant,String id){return new ProjectRef(new TenantId(tenant),id);}
 public record Input(long expectedRequirementRevision,long expectedLinkRevision,UUID requestId,UUID targetId,Long targetRevision){}
 @GetMapping public ApiResponse<RequirementTargetVersion> get(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId){var p=project(tenantId,projectId);return ApiResponse.success(targets.get(contexts.forProject(auth,p),p,requirementId));}
 @PutMapping public ApiResponse<RequirementTargetVersion> change(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId,@RequestBody Input input){var p=project(tenantId,projectId);return ApiResponse.success(targets.change(contexts.forProject(auth,p),p,requirementId,input.expectedRequirementRevision(),input.expectedLinkRevision(),input.requestId(),input.targetId(),input.targetRevision()));}
 @GetMapping("/history") public ApiResponse<RequirementTargetVersionHistoryPage> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId,@RequestParam(required=false) Long before,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(targets.history(contexts.forProject(auth,p),p,requirementId,before,limit));}
}
