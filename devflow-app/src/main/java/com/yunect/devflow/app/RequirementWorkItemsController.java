package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.workitem.api.RequirementWorkItemPage;
import com.yunect.devflow.workitem.api.WorkItemRequirementLinkService;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/requirements/{requirementId}/work-items")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
public final class RequirementWorkItemsController {
    private final ProjectContextFactory contexts;
    private final RequirementReadPort requirements;
    private final WorkItemRequirementLinkService links;
    public RequirementWorkItemsController(ProjectContextFactory contexts, RequirementReadPort requirements, WorkItemRequirementLinkService links) {
        this.contexts = contexts; this.requirements = requirements; this.links = links;
    }
    @GetMapping public ApiResponse<RequirementWorkItemPage> list(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID requirementId, @RequestParam(required = false) UUID after,
            @RequestParam(defaultValue = "50") int limit,@RequestParam(required=false) String status) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        var context = contexts.forProject(auth, project);
        requirements.getCurrent(context, project, requirementId);
        var selected=status==null?null:com.yunect.devflow.workitem.api.WorkItemStatus.valueOf(status);
        var result=links.linkedWorkItems(context, project, requirementId, after, limit, selected);
        requirements.getCurrent(context,project,requirementId);
        return ApiResponse.success(result);
    }
    @GetMapping("/summary") public ApiResponse<WorkItemRequirementLinkService.Summary> summary(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId,@RequestParam long version) {
        var project=new ProjectRef(new TenantId(tenantId),projectId);var context=contexts.forProject(auth,project);
        requirements.getVersion(context,project,requirementId,version);var result=links.linkedWorkSummary(context,project,requirementId,version);requirements.getVersion(context,project,requirementId,version);
        return ApiResponse.success(result);
    }
}
