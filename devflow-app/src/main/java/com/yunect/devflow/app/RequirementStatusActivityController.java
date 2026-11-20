package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.RequirementStatusActivity;
import com.yunect.devflow.requirement.api.RequirementStatusActivityQuery;
import com.yunect.devflow.security.api.TenantId;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/requirements/activity/status")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true'")
public final class RequirementStatusActivityController {
 private final ProjectContextFactory contexts;private final RequirementStatusActivityQuery query;
 public RequirementStatusActivityController(ProjectContextFactory contexts,RequirementStatusActivityQuery query){this.contexts=contexts;this.query=query;}
 @GetMapping public ApiResponse<List<RequirementStatusActivity>> recent(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(defaultValue="20") int limit){var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(query.recentStatusChanges(contexts.forProject(auth,project),project,limit));}
}
