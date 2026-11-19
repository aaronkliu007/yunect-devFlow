package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.workitem.api.*;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/work-items")
@ConditionalOnProperty(prefix = "devflow.work-item.api", name = "enabled", havingValue = "true")
public final class WorkItemController {
    private final ProjectContextFactory contexts;
    private final IdempotentWorkItemCommandService commands;
    private final WorkItemQueryService queries;
    private final WorkItemStatusService statuses;
    private final WorkItemAssignmentService assignments;
    public WorkItemController(ProjectContextFactory contexts, IdempotentWorkItemCommandService commands, WorkItemQueryService queries, WorkItemStatusService statuses, WorkItemAssignmentService assignments) {
        this.contexts = contexts; this.commands = commands; this.queries = queries; this.statuses = statuses; this.assignments = assignments;
    }
    public record CreateInput(UUID id, String title, WorkItemType type) {}
    public record TransitionInput(long expectedVersion, WorkItemStatus status) {}
    public record AssignmentInput(long expectedVersion, String issuer, String subject) {}
    @PostMapping public ApiResponse<WorkItemView> create(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @RequestBody CreateInput input) {
        if (input.id() == null || input.title() == null) throw new IllegalArgumentException("id and title required");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        var context = contexts.forProject(auth, project);
        return ApiResponse.success(commands.create(context, new WorkItemId(input.id()), new CreateWorkItemCommand(project, input.title(), input.type() == null ? WorkItemType.TASK : input.type())));
    }
    @GetMapping public ApiResponse<List<WorkItemView>> list(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(queries.list(contexts.forProject(auth, project), project));
    }
    @PatchMapping("/{id}/status") public ApiResponse<WorkItemView> transition(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @RequestBody TransitionInput input) {
        if (input.status() == null) throw new IllegalArgumentException("status required");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(statuses.transition(contexts.forProject(auth, project),
                project, new WorkItemId(id), input.expectedVersion(), input.status()));
    }
    @GetMapping("/{id}/history") public ApiResponse<List<WorkItemHistoryEntry>> history(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(statuses.history(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
    @PutMapping("/{id}/assignee") public ApiResponse<WorkItemView> assign(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @RequestBody AssignmentInput input) {
        if ((input.issuer() == null) != (input.subject() == null)) throw new IllegalArgumentException("issuer and subject must both be present or absent");
        var target = input.issuer() == null ? null : new SubjectRef(input.issuer(), input.subject(), true);
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(assignments.assign(contexts.forProject(auth, project), project, new WorkItemId(id), input.expectedVersion(), target));
    }
    @GetMapping("/{id}/assignment-history") public ApiResponse<List<WorkItemAssignmentEntry>> assignmentHistory(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(assignments.assignmentHistory(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
}
