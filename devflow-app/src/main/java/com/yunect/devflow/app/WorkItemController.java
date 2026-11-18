package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.oidc.OidcContextFactory;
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
    private final OidcContextFactory contexts;
    private final IdempotentWorkItemCommandService commands;
    private final WorkItemQueryService queries;
    public WorkItemController(OidcContextFactory contexts, IdempotentWorkItemCommandService commands, WorkItemQueryService queries) {
        this.contexts = contexts; this.commands = commands; this.queries = queries;
    }
    public record CreateInput(UUID id, String title) {}
    @PostMapping public ApiResponse<WorkItemView> create(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @RequestBody CreateInput input) {
        if (input.id() == null || input.title() == null) throw new IllegalArgumentException("id and title required");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        var context = contexts.create(auth, project.tenantId(), UUID.randomUUID().toString());
        return ApiResponse.success(commands.create(context, new WorkItemId(input.id()), new CreateWorkItemCommand(project, input.title())));
    }
    @GetMapping public ApiResponse<List<WorkItemView>> list(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(queries.list(contexts.create(auth, project.tenantId(), UUID.randomUUID().toString()), project));
    }
}
