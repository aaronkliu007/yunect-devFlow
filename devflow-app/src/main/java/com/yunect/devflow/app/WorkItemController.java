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
    private final WorkItemDetailsService details;
    private final WorkItemPlanService plans;
    private final WorkItemCommentService comments;
    public WorkItemController(ProjectContextFactory contexts, IdempotentWorkItemCommandService commands, WorkItemQueryService queries, WorkItemStatusService statuses, WorkItemAssignmentService assignments, WorkItemDetailsService details, WorkItemPlanService plans, WorkItemCommentService comments) {
        this.contexts = contexts; this.commands = commands; this.queries = queries; this.statuses = statuses; this.assignments = assignments; this.details = details; this.plans = plans; this.comments = comments;
    }
    public record CreateInput(UUID id, String title, WorkItemType type) {}
    public record TransitionInput(long expectedVersion, WorkItemStatus status, String reason) {}
    public record AssignmentInput(long expectedVersion, String issuer, String subject) {}
    public record DetailInput(long expectedVersion, String description, String reproduction, String expected, String actual) {}
    public record PlanInput(long expectedVersion, String title, WorkItemPriority priority, java.time.LocalDate startDate, java.time.LocalDate dueDate) {}
    public record EstimateInput(long expectedVersion, java.math.BigDecimal hours, Boolean clear) {}
    public record VerificationInput(long expectedVersion, DefectVerificationResult result, String notes) {}
    public record SubmitVerificationInput(long expectedVersion, String reviewerIssuer, String reviewerSubject) {}
    public record CommentInput(UUID id, String body) {}
    @PostMapping("/{id}/submit-verification") public ApiResponse<WorkItemView> submitDefectForVerification(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @RequestBody SubmitVerificationInput input) {
        if (input.reviewerIssuer() == null || input.reviewerSubject() == null) throw new IllegalArgumentException("reviewer required");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(statuses.submitDefectForVerification(contexts.forProject(auth, project), project, new WorkItemId(id), input.expectedVersion(), new SubjectRef(input.reviewerIssuer(), input.reviewerSubject(), true)));
    }
    @PostMapping("/{id}/verification") public ApiResponse<WorkItemView> verifyDefect(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @RequestBody VerificationInput input) {
        if (input.result() == null) throw new IllegalArgumentException("verification result required");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(statuses.verifyDefect(contexts.forProject(auth, project), project, new WorkItemId(id), input.expectedVersion(), input.result(), input.notes()));
    }
    @GetMapping("/{id}/verification") public ApiResponse<List<DefectVerification>> defectVerifications(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(statuses.defectVerifications(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
    @PostMapping("/{id}/comments") public ApiResponse<WorkItemComment> addComment(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @RequestBody CommentInput input) {
        if (input.id() == null) throw new IllegalArgumentException("comment id required");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(comments.addComment(contexts.forProject(auth, project), project, new WorkItemId(id), input.id(), input.body()));
    }
    @GetMapping("/{id}/comments") public ApiResponse<List<WorkItemComment>> comments(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(comments.comments(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
    @GetMapping("/{id}/comments/page") public ApiResponse<WorkItemCommentPage> commentPage(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @RequestParam(required = false) UUID before, @RequestParam(defaultValue = "50") int limit) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(comments.commentPage(contexts.forProject(auth, project), project, new WorkItemId(id), before, limit));
    }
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
    @GetMapping("/summary/status") public ApiResponse<List<WorkItemStatusCount>> statusSummary(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(queries.statusSummary(contexts.forProject(auth, project), project));
    }
    @GetMapping("/activity/status") public ApiResponse<List<WorkItemStatusActivity>> statusActivity(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @RequestParam(defaultValue = "20") int limit) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(statuses.recentStatusChanges(contexts.forProject(auth, project), project, limit));
    }
    @GetMapping("/mine") public ApiResponse<WorkItemPage> mine(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId,
            @RequestParam(required = false) UUID before, @RequestParam(defaultValue = "50") int limit) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        var context = contexts.forProject(auth, project);
        var actor = context.subject();
        if (!actor.issuer().equals(actor.issuer().strip()) || !actor.subject().equals(actor.subject().strip())) throw new SecurityException("identity cannot be normalized for filtering");
        return ApiResponse.success(queries.searchWorkItems(context, project, new WorkItemFilter(null, null, actor.issuer(), actor.subject(), null), before, limit));
    }
    @GetMapping("/mine/unfinished") public ApiResponse<WorkItemPage> unfinishedMine(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId,
            @RequestParam(required = false) UUID before, @RequestParam(defaultValue = "50") int limit) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(queries.unfinishedPersonalWork(contexts.forProject(auth, project), project, before, limit));
    }
    @GetMapping("/mine/unfinished/planned") public ApiResponse<PersonalWorkPage> unfinishedMineWithPlans(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId,
            @RequestParam(required = false) UUID before, @RequestParam(defaultValue = "50") int limit) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(queries.unfinishedPersonalWorkWithPlans(contexts.forProject(auth, project), project, before, limit));
    }
    @GetMapping("/mine/planned") public ApiResponse<PersonalWorkPage> mineWithPlans(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId,
            @RequestParam(required = false) UUID before, @RequestParam(defaultValue = "50") int limit) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(queries.personalWorkPage(contexts.forProject(auth, project), project, before, limit));
    }
    @GetMapping("/page") public ApiResponse<WorkItemPage> page(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId,
            @RequestParam(required = false) WorkItemType type, @RequestParam(required = false) WorkItemStatus status,
            @RequestParam(required = false) String assigneeIssuer, @RequestParam(required = false) String assigneeSubject, @RequestParam(required = false) String keyword,
            @RequestParam(required = false) UUID before, @RequestParam(defaultValue = "50") int limit, @RequestParam(required = false) UUID iterationId) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(queries.searchWorkItems(contexts.forProject(auth, project), project, new WorkItemFilter(type, status, assigneeIssuer, assigneeSubject, keyword, iterationId), before, limit));
    }
    @GetMapping("/{id}") public ApiResponse<WorkItemView> get(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(queries.get(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
    @PatchMapping("/{id}/status") public ApiResponse<WorkItemView> transition(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @RequestBody TransitionInput input) {
        if (input.status() == null) throw new IllegalArgumentException("status required");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(statuses.transition(contexts.forProject(auth, project),
                project, new WorkItemId(id), input.expectedVersion(), input.status(), input.reason()));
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
    @GetMapping("/{id}/details") public ApiResponse<WorkItemDetailsView> details(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(details.details(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
    @PutMapping("/{id}/details") public ApiResponse<WorkItemView> updateDetails(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @RequestBody DetailInput input) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(details.updateDetails(contexts.forProject(auth, project), project, new WorkItemId(id), input.expectedVersion(),
                new WorkItemDetails(input.description(), input.reproduction(), input.expected(), input.actual())));
    }
    @GetMapping("/{id}/details/history") public ApiResponse<List<WorkItemDetailHistoryEntry>> detailHistory(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(details.detailHistory(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
    @GetMapping("/{id}/plan") public ApiResponse<WorkItemPlanView> plan(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(plans.plan(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
    @GetMapping("/{id}/estimate") public ApiResponse<WorkItemEstimateView> estimate(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(plans.estimate(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
    @PutMapping("/{id}/estimate") public ApiResponse<WorkItemView> updateEstimate(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id, @RequestBody EstimateInput input) {
        if ((input.hours() == null) != Boolean.TRUE.equals(input.clear())) throw new IllegalArgumentException("provide hours or explicitly clear");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(plans.updateEstimate(contexts.forProject(auth, project), project, new WorkItemId(id), input.expectedVersion(), input.hours()));
    }
    @GetMapping("/{id}/estimate/history") public ApiResponse<List<WorkItemEstimateHistoryEntry>> estimateHistory(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(plans.estimateHistory(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
    @PutMapping("/{id}/plan") public ApiResponse<WorkItemView> updatePlan(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @RequestBody PlanInput input) {
        if (input.priority() == null) throw new IllegalArgumentException("priority required");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(plans.updatePlan(contexts.forProject(auth, project), project, new WorkItemId(id), input.expectedVersion(),
                new WorkItemPlan(input.title(), input.priority(), input.startDate(), input.dueDate())));
    }
    @GetMapping("/{id}/plan/history") public ApiResponse<List<WorkItemPlanHistoryEntry>> planHistory(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(plans.planHistory(contexts.forProject(auth, project), project, new WorkItemId(id)));
    }
}
