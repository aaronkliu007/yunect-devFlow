package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.time.api.*;
import com.yunect.devflow.workitem.api.WorkItemId;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/time-entries")
@ConditionalOnProperty(prefix = "devflow.modules.time", name = "enabled", havingValue = "true")
public final class TimeEntryController {
    private final ProjectContextFactory contexts;
    private final TimeEntryService entries;
    public TimeEntryController(ProjectContextFactory contexts, TimeEntryService entries) { this.contexts = contexts; this.entries = entries; }
    public record Input(UUID id, UUID workItemId, LocalDate workDate, BigDecimal hours, String activity, String description) {}
    @PostMapping public ApiResponse<TimeEntryView> record(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @RequestBody Input input) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        if (input.id() == null || input.workItemId() == null) throw new IllegalArgumentException("id and work item required");
        return ApiResponse.success(entries.record(contexts.forProject(auth, project), project, new TimeEntryCommand(input.id(), new WorkItemId(input.workItemId()), input.workDate(), input.hours(), input.activity(), input.description())));
    }
    @GetMapping public ApiResponse<List<TimeEntryView>> mine(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(entries.mine(contexts.forProject(auth, project), project));
    }
}
