package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.workitem.api.WorkItemPage;
import com.yunect.devflow.workitem.internal.WorkItemHierarchyService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
import java.util.UUID;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/work-items/tree")
@ConditionalOnProperty(prefix="devflow.work-item.api",name="enabled",havingValue="true")
public final class WorkItemTreeController {
 private final ProjectContextFactory contexts;private final WorkItemHierarchyService tree;
 public WorkItemTreeController(ProjectContextFactory contexts,WorkItemHierarchyService tree){this.contexts=contexts;this.tree=tree;}
 @GetMapping("/roots") public ApiResponse<WorkItemPage> roots(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit){var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(tree.roots(contexts.forProject(auth,project),project,after,limit));}
}
