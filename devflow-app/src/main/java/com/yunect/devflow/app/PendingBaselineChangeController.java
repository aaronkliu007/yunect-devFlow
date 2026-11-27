package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.PendingBaselineChangePage;
import com.yunect.devflow.requirement.internal.RequirementChangeService;
import com.yunect.devflow.security.api.TenantId;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/baseline/pending-changes")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' && '${devflow.modules.baseline.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class PendingBaselineChangeController {
 private final ProjectContextFactory contexts;private final RequirementChangeService changes;
 public PendingBaselineChangeController(ProjectContextFactory contexts,RequirementChangeService changes){this.contexts=contexts;this.changes=changes;}
 @GetMapping public ApiResponse<PendingBaselineChangePage> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit){var p=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(changes.pendingBaseline(contexts.forProject(auth,p),p,after,limit));}
}
