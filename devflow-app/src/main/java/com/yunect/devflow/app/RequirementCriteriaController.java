package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.RequirementCriteria;
import com.yunect.devflow.requirement.api.RequirementCriteriaHistoryPage;
import com.yunect.devflow.requirement.internal.RequirementCriteriaService;
import com.yunect.devflow.security.api.TenantId;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
import java.util.UUID;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/requirements/{requirementId}/acceptance-criteria")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true'")
public final class RequirementCriteriaController {
 private final ProjectContextFactory contexts;private final RequirementCriteriaService criteria;
 public RequirementCriteriaController(ProjectContextFactory contexts,RequirementCriteriaService criteria){this.contexts=contexts;this.criteria=criteria;}
 public record Input(long expectedVersion,UUID requestId,String criteria){}
 private ProjectRef project(String tenant,String id){return new ProjectRef(new TenantId(tenant),id);}
 @GetMapping("/{version}") public ApiResponse<RequirementCriteria> get(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId,@PathVariable long version){var p=project(tenantId,projectId);return ApiResponse.success(criteria.get(contexts.forProject(auth,p),p,requirementId,version));}
 @PutMapping public ApiResponse<RequirementCriteria> change(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId,@RequestBody Input input){var p=project(tenantId,projectId);return ApiResponse.success(criteria.change(contexts.forProject(auth,p),p,requirementId,input.expectedVersion(),input.requestId(),input.criteria()));}
 @GetMapping("/history") public ApiResponse<RequirementCriteriaHistoryPage> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId,@RequestParam(required=false) Long before,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(criteria.history(contexts.forProject(auth,p),p,requirementId,before,limit));}

}
