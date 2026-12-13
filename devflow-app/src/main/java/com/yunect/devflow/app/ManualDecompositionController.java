package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.requirement.api.RequirementTargetVersionPort;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.workitem.api.InitialWorkItemCreationService;
import com.yunect.devflow.workitem.api.WorkItemRequirementLinkService;
import com.yunect.devflow.workitem.api.WorkItemPriority;
import com.yunect.devflow.workitem.api.WorkItemTargetVersionPort;
import com.yunect.devflow.workitem.api.WorkItemQueryService;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/requirements/{requirementId}/manual-tasks")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
public final class ManualDecompositionController {
    private final ProjectContextFactory contexts;
    private final ManualDecomposition service;
    private final boolean sourceBoundCreationAvailable;
    public ManualDecompositionController(ProjectContextFactory contexts, RequirementReadPort requirements,
            WorkItemRequirementLinkService links, ObjectProvider<InitialWorkItemCreationService> initial,
            ObjectProvider<RequirementTargetVersionPort> requirementTargets, ObjectProvider<WorkItemTargetVersionPort> workTargets,
            ObjectProvider<WorkItemQueryService> workItems) {
        this.contexts = contexts; var creator=initial.getIfAvailable(); this.sourceBoundCreationAvailable=creator!=null; this.service = new ManualDecomposition(requirements, links, creator, requirementTargets.getIfAvailable(), workTargets.getIfAvailable(), workItems.getIfAvailable());
    }
    public record PlanningInput(String assigneeIssuer, String assigneeSubject, LocalDate startDate, LocalDate dueDate, WorkItemPriority priority) {}
    public record CandidateInput(UUID id, String title, PlanningInput planning) {}
    public record TargetInput(long linkRevision, UUID targetId, Long targetRevision) {}
    public record Input(long requirementVersion, List<CandidateInput> tasks, TargetInput inheritTarget) {
        public Input(long requirementVersion, List<CandidateInput> tasks) { this(requirementVersion, tasks, null); }
    }
    public record TaskResult(UUID id, String outcome) {}

    @PostMapping public ApiResponse<List<TaskResult>> create(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID requirementId, @RequestBody Input input) {
        if (!sourceBoundCreationAvailable) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "source-bound task creation is unavailable");
        if (input.tasks() == null || input.tasks().stream().anyMatch(java.util.Objects::isNull)) throw new IllegalArgumentException("tasks required");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        var tasks = input.tasks().stream().map(item -> {
            var plan = item.planning();
            if (plan == null) return new ManualDecomposition.Candidate(item.id(), item.title());
            if ((plan.assigneeIssuer() == null) != (plan.assigneeSubject() == null) || (plan.assigneeIssuer() != null && (plan.assigneeIssuer().isBlank() || plan.assigneeSubject().isBlank()))) throw new IllegalArgumentException("invalid assignee");
            var assignee = plan.assigneeIssuer() == null ? null : new SubjectRef(plan.assigneeIssuer(), plan.assigneeSubject(), true);
            return new ManualDecomposition.Candidate(item.id(), item.title(), assignee, plan.startDate(), plan.dueDate(), true, plan.priority()==null?WorkItemPriority.NORMAL:plan.priority());
        }).toList();
        var target=input.inheritTarget()==null?null:new ManualDecomposition.TargetSnapshot(input.inheritTarget().linkRevision(),input.inheritTarget().targetId(),input.inheritTarget().targetRevision());
        return ApiResponse.success(service.create(contexts.forProject(auth, project), project, requirementId, input.requirementVersion(), tasks, target)
                .stream().map(result -> new TaskResult(result.id(), result.outcome().name())).toList());
    }
}
