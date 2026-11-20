package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.workitem.api.IdempotentWorkItemCommandService;
import com.yunect.devflow.workitem.api.InitialWorkItemCreationService;
import com.yunect.devflow.workitem.api.WorkItemRequirementLinkService;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/requirements/{requirementId}/manual-tasks")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
public final class ManualDecompositionController {
    private final ProjectContextFactory contexts;
    private final ManualDecomposition service;
    public ManualDecompositionController(ProjectContextFactory contexts, RequirementReadPort requirements,
            IdempotentWorkItemCommandService commands, WorkItemRequirementLinkService links, ObjectProvider<InitialWorkItemCreationService> initial) {
        this.contexts = contexts; this.service = new ManualDecomposition(requirements, commands, links, initial.getIfAvailable());
    }
    public record PlanningInput(String assigneeIssuer, String assigneeSubject, LocalDate startDate, LocalDate dueDate) {}
    public record CandidateInput(UUID id, String title, PlanningInput planning) {}
    public record Input(long requirementVersion, List<CandidateInput> tasks) {}
    public record TaskResult(UUID id, String outcome) {}

    @PostMapping public ApiResponse<List<TaskResult>> create(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID requirementId, @RequestBody Input input) {
        if (input.tasks() == null || input.tasks().stream().anyMatch(java.util.Objects::isNull)) throw new IllegalArgumentException("tasks required");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        var tasks = input.tasks().stream().map(item -> {
            var plan = item.planning();
            if (plan == null) return new ManualDecomposition.Candidate(item.id(), item.title());
            if ((plan.assigneeIssuer() == null) != (plan.assigneeSubject() == null) || (plan.assigneeIssuer() != null && (plan.assigneeIssuer().isBlank() || plan.assigneeSubject().isBlank()))) throw new IllegalArgumentException("invalid assignee");
            var assignee = plan.assigneeIssuer() == null ? null : new SubjectRef(plan.assigneeIssuer(), plan.assigneeSubject(), true);
            return new ManualDecomposition.Candidate(item.id(), item.title(), assignee, plan.startDate(), plan.dueDate(), true);
        }).toList();
        return ApiResponse.success(service.create(contexts.forProject(auth, project), project, requirementId, input.requirementVersion(), tasks)
                .stream().map(result -> new TaskResult(result.id(), result.outcome().name())).toList());
    }
}
