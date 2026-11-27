package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.time.api.*;
import com.yunect.devflow.workitem.api.WorkItemId;
import com.yunect.devflow.workitem.api.WorkItemQueryService;
import org.springframework.beans.factory.annotation.Autowired;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/time-entries")
@ConditionalOnProperty(prefix = "devflow.modules.time", name = "enabled", havingValue = "true")
public final class TimeEntryController {
    private final ProjectContextFactory contexts;
    private final TimeEntryService entries;
    private WorkItemQueryService workItems;
    @Autowired(required=false) void setWorkItems(WorkItemQueryService workItems){this.workItems=workItems;}
    public TimeEntryController(ProjectContextFactory contexts, TimeEntryService entries) { this.contexts = contexts; this.entries = entries; }
    public record Input(UUID id, UUID workItemId, LocalDate workDate, BigDecimal hours, String activity, String description) {}
    public record CorrectionInput(long expectedVersion, LocalDate workDate, BigDecimal hours, String activity, String description, String reason, UUID requestId) {}
    public record VoidInput(long expectedVersion, String reason, UUID requestId) {}
    public record ProjectCorrectionInput(String actorIssuer, String actorSubject, long expectedVersion, LocalDate workDate, BigDecimal hours, String activity, String description, String reason, UUID requestId) {}
    public record ProjectVoidInput(String actorIssuer, String actorSubject, long expectedVersion, String reason, UUID requestId) {}
    @PostMapping public ApiResponse<TimeEntryView> record(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @RequestBody Input input) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        if (input.id() == null || input.workItemId() == null) throw new IllegalArgumentException("id and work item required");
        return ApiResponse.success(entries.record(contexts.forProject(auth, project), project, new TimeEntryCommand(input.id(), new WorkItemId(input.workItemId()), input.workDate(), input.hours(), input.activity(), input.description())));
    }
    @GetMapping public ApiResponse<List<TimeEntryView>> mine(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(entries.mine(contexts.forProject(auth, project), project));
    }
    @PutMapping("/{id}") public ApiResponse<TimeEntryView> correct(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id, @RequestBody CorrectionInput input) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        var context=contexts.forProject(auth,project);var correction=new TimeEntryCorrection(input.workDate(),input.hours(),input.activity(),input.description(),input.reason());return ApiResponse.success(input.requestId()==null?entries.correct(context,project,id,input.expectedVersion(),correction):entries.correctWithRequest(context,project,id,input.expectedVersion(),correction,input.requestId()));
    }
    @PostMapping("/{id}/void") public ApiResponse<TimeEntryView> cancel(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id, @RequestBody VoidInput input) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        var context=contexts.forProject(auth,project);return ApiResponse.success(input.requestId()==null?entries.voidEntry(context,project,id,input.expectedVersion(),input.reason()):entries.voidWithRequest(context,project,id,input.expectedVersion(),input.reason(),input.requestId()));
    }
    @PutMapping("/{id}/project-correction") public ApiResponse<TimeEntryView> projectCorrection(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id, @RequestBody ProjectCorrectionInput input) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        var context=contexts.forProject(auth,project);var correction=new TimeEntryCorrection(input.workDate(),input.hours(),input.activity(),input.description(),input.reason());return ApiResponse.success(input.requestId()==null?entries.correctProject(context,project,id,input.actorIssuer(),input.actorSubject(),input.expectedVersion(),correction):entries.correctProjectWithRequest(context,project,id,input.actorIssuer(),input.actorSubject(),input.expectedVersion(),correction,input.requestId()));
    }
    @PostMapping("/{id}/project-void") public ApiResponse<TimeEntryView> projectVoid(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id, @RequestBody ProjectVoidInput input) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        var context=contexts.forProject(auth,project);return ApiResponse.success(input.requestId()==null?entries.voidProject(context,project,id,input.actorIssuer(),input.actorSubject(),input.expectedVersion(),input.reason()):entries.voidProjectWithRequest(context,project,id,input.actorIssuer(),input.actorSubject(),input.expectedVersion(),input.reason(),input.requestId()));
    }
    @GetMapping("/{id}/history") public ApiResponse<List<TimeEntryHistory>> history(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(entries.history(contexts.forProject(auth, project), project, id));
    }
    @GetMapping("/{id}/project-history") public ApiResponse<List<TimeEntryHistory>> projectHistory(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id,
            @RequestParam String actorIssuer, @RequestParam String actorSubject) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(entries.projectHistory(contexts.forProject(auth, project), project, id, actorIssuer, actorSubject));
    }
    @GetMapping("/page") public ApiResponse<TimeEntryPage> page(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to, @RequestParam(required = false) UUID workItemId,
            @RequestParam(required = false) String before, @RequestParam(defaultValue = "50") int limit) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(entries.myPage(contexts.forProject(auth, project), project, new TimeEntryFilter(from,to,workItemId,null,null), before, limit));
    }
    @GetMapping("/project-page") public ApiResponse<TimeEntryPage> projectPage(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to, @RequestParam(required = false) UUID workItemId,
            @RequestParam(required = false) String actorIssuer, @RequestParam(required = false) String actorSubject, @RequestParam(required = false) String activity, @RequestParam(defaultValue = "false") boolean activeOnly, @RequestParam(required = false) String before, @RequestParam(defaultValue = "50") int limit) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(entries.projectPage(contexts.forProject(auth, project), project, new TimeEntryFilter(from,to,workItemId,actorIssuer,actorSubject,activity,activeOnly), before, limit));
    }
    @GetMapping("/summary") public ApiResponse<TimeEntrySummary> summary(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to, @RequestParam(required = false) UUID workItemId,
            @RequestParam(required = false) String actorIssuer, @RequestParam(required = false) String actorSubject, @RequestParam(required = false) String activity, @RequestParam(defaultValue = "false") boolean activeOnly) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(entries.summary(contexts.forProject(auth, project), project, new TimeEntryFilter(from,to,workItemId,actorIssuer,actorSubject,activity,activeOnly)));
    }
    @GetMapping("/export") public ResponseEntity<String> exportMine(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to, @RequestParam(required = false) UUID workItemId) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return csv(new TimeEntryCsvExport(entries,workItems).export(contexts.forProject(auth, project), project, new TimeEntryFilter(from,to,workItemId,null,null), false));
    }
    @GetMapping("/project-export") public ResponseEntity<String> exportProject(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to, @RequestParam(required = false) UUID workItemId,
            @RequestParam(required = false) String actorIssuer, @RequestParam(required = false) String actorSubject, @RequestParam(required = false) String activity, @RequestParam(defaultValue = "false") boolean activeOnly) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return csv(new TimeEntryCsvExport(entries,workItems).export(contexts.forProject(auth, project), project, new TimeEntryFilter(from,to,workItemId,actorIssuer,actorSubject,activity,activeOnly), true));
    }
    static ResponseEntity<String> csv(String content) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .header("Content-Disposition", "attachment; filename=devflow-time.csv").header("Cache-Control", "no-store").body(content);
    }
}
