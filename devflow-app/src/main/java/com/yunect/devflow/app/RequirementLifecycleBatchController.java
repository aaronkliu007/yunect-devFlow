package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.RequirementLifecycleSummary;
import com.yunect.devflow.requirement.api.RequirementPage;
import com.yunect.devflow.requirement.internal.RequirementLifecycleService;
import com.yunect.devflow.security.api.TenantId;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
import java.util.*;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/requirements/lifecycle")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true'")
public final class RequirementLifecycleBatchController {
 private final ProjectContextFactory contexts;private final RequirementLifecycleService lifecycle;
 public RequirementLifecycleBatchController(ProjectContextFactory contexts,RequirementLifecycleService lifecycle){this.contexts=contexts;this.lifecycle=lifecycle;}
 @GetMapping("/summary") public ApiResponse<Map<String,Long>> summary(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId){var p=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(lifecycle.statusCounts(contexts.forProject(auth,p),p));}
 @GetMapping("/batch") public ApiResponse<Map<UUID,RequirementLifecycleSummary>> batch(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam List<UUID> ids){var p=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(lifecycle.batch(contexts.forProject(auth,p),p,ids));}
 @GetMapping("/page") public ApiResponse<RequirementPage> page(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(defaultValue="ALL") String status,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="100") int limit,@RequestParam(defaultValue="") String keyword,@RequestParam(required=false) UUID iterationId){var p=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(lifecycle.search(contexts.forProject(auth,p),p,status,after,limit,keyword,iterationId));}

}
