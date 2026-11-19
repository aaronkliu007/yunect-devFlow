package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.requirement.api.RequirementChildPage;
import com.yunect.devflow.requirement.internal.RequirementHierarchyService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
import java.util.UUID;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/requirements/tree")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true'")
public final class RequirementTreeController {
 private final ProjectContextFactory contexts;private final RequirementHierarchyService tree;
 public RequirementTreeController(ProjectContextFactory contexts,RequirementHierarchyService tree){this.contexts=contexts;this.tree=tree;}
 @GetMapping("/roots") public ApiResponse<RequirementChildPage> roots(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit){var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(tree.roots(contexts.forProject(auth,project),project,after,limit));}
}
