package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.workitem.api.WorkItemTargetItemsPage;
import com.yunect.devflow.workitem.internal.WorkItemTargetVersionService;
import com.yunect.devflow.security.api.TenantId;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
import java.util.UUID;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/work-items/by-target-version/{versionId}")
@ConditionalOnExpression("'${devflow.work-item.api.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class WorkItemVersionReferencesController {
 private final ProjectContextFactory contexts;private final WorkItemTargetVersionService targets;
 public WorkItemVersionReferencesController(ProjectContextFactory contexts,WorkItemTargetVersionService targets){this.contexts=contexts;this.targets=targets;}
 @GetMapping public ApiResponse<WorkItemTargetItemsPage> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID versionId,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit){var p=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(targets.references(contexts.forProject(auth,p),p,versionId,after,limit));}
}
