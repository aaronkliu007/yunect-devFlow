package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.workitem.api.*;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/work-items/{id}/requirement-link")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
public final class WorkItemRequirementLinkController {
    private final ProjectContextFactory contexts;
    private final WorkItemRequirementLinkService links;
    public WorkItemRequirementLinkController(ProjectContextFactory contexts, WorkItemRequirementLinkService links) { this.contexts = contexts; this.links = links; }
    public record LinkInput(long expectedVersion, UUID requirementId, long requirementVersion) {}
    public record UnlinkInput(long expectedVersion) {}
    public record LinkResponse(WorkItemRequirementLink link) {}
    @PutMapping public ApiResponse<WorkItemView> link(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId,
            @PathVariable UUID id, @RequestBody LinkInput input) {
        if (input.requirementId() == null) throw new IllegalArgumentException("requirement required");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(links.linkRequirement(contexts.forProject(auth, project), project, new WorkItemId(id), input.expectedVersion(), input.requirementId(), input.requirementVersion()));
    }
    @DeleteMapping public ApiResponse<WorkItemView> unlink(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId,
            @PathVariable UUID id, @RequestBody UnlinkInput input) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(links.unlinkRequirement(contexts.forProject(auth, project), project, new WorkItemId(id), input.expectedVersion()));
    }
    @GetMapping public ApiResponse<LinkResponse> get(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(new LinkResponse(links.requirementLink(contexts.forProject(auth, project), project, new WorkItemId(id))));
    }
    @GetMapping("/history") public ApiResponse<List<WorkItemRequirementLinkEvent>> history(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(links.requirementLinkHistory(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
}
