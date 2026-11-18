package com.yunect.devflow.app;

import com.yunect.devflow.ai.api.*;
import com.yunect.devflow.ai.internal.*;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectAction;
import com.yunect.devflow.requirement.api.RequirementVersion;
import com.yunect.devflow.requirement.internal.RequirementService;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.yunect.foundation.model.TextModel;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}")
@ConditionalOnProperty(prefix = "devflow.api", name = "enabled", havingValue = "true")
public final class AiWorkflowController {
    private final OidcContextFactory contexts;
    private final RequirementService requirements;
    private final AiRunService runs;
    private final JdbcAiRunStore store;
    private final SourceContentPort sources;
    private final ObjectProvider<TextModel> models;
    private final ProjectAccessPort projectAccess;

    public AiWorkflowController(OidcContextFactory contexts, RequirementService requirements, AiRunService runs,
            JdbcAiRunStore store, SourceContentPort sources, ObjectProvider<TextModel> models, ProjectAccessPort projectAccess) {
        this.contexts = contexts; this.requirements = requirements; this.runs = runs;
        this.store = store; this.sources = sources; this.models = models; this.projectAccess = projectAccess;
    }
    public record RequirementInput(UUID id, String title, String description) {
        public RequirementInput {
            if (title == null || title.isBlank() || description == null) throw new IllegalArgumentException("title and description are required");
        }
    }
    public record RunInput(UUID id, UUID requirementId, long version, String skillId) {}
    public record ReviewInput(long expectedRevision, String content, ReviewDecision decision) {}

    @PostMapping("/requirements")
    public ApiResponse<RequirementVersion> createRequirement(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @RequestBody RequirementInput input) {
        var project = project(tenantId, projectId);
        return ApiResponse.success(requirements.create(context(auth, project), input.id() == null ? UUID.randomUUID() : input.id(), project, input.title(), input.description()));
    }

    @GetMapping("/requirements/{id}/versions/{version}")
    public ApiResponse<RequirementVersion> requirementVersion(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @PathVariable long version) {
        var project = project(tenantId, projectId);
        return ApiResponse.success(requirements.getVersion(context(auth, project), project, id, version));
    }

    @PostMapping("/ai-runs")
    public ApiResponse<AiRun> createRun(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @RequestBody RunInput input) {
        var project = project(tenantId, projectId);
        if (input.requirementId() == null || input.version() < 1) throw new IllegalArgumentException("requirement version is required");
        if (!AiRunProcessor.supports(input.skillId())) throw new IllegalArgumentException("unsupported skill");
        var request = new AiRunRequest(project, input.skillId(), List.of(new SourceReference("requirement", input.requirementId().toString(), Long.toString(input.version()))));
        return ApiResponse.success(runs.create(context(auth, project), request, input.id() == null ? UUID.randomUUID() : input.id()));
    }

    @PostMapping("/ai-runs/{id}/execute")
    public ApiResponse<AiRun> execute(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id) {
        var project = project(tenantId, projectId);
        var trusted = context(auth, project);
        var run = scopedRun(trusted, project, id);
        var model = models.getIfAvailable();
        if (model == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "model is not configured");
        new AiRunProcessor(runs, store, sources, model).execute(trusted, run.id());
        return ApiResponse.success(scopedRun(trusted, project, id));
    }

    @GetMapping("/ai-runs/{id}")
    public ApiResponse<RunView> run(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id) {
        var project = project(tenantId, projectId);
        var trusted = context(auth, project);
        var run = scopedRun(trusted, project, id);
        return ApiResponse.success(new RunView(run, runs.findResult(trusted, id).orElse(null), store.latestReview(id).orElse(null)));
    }
    public record RunView(AiRun run, String draft, AiReview review) {}
    public record RecoveryResult(boolean recovered, AiRun run) {}

    @PostMapping("/ai-runs/{id}/recover")
    public ApiResponse<RecoveryResult> recover(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id) {
        var project = project(tenantId, projectId);
        var trusted = context(auth, project);
        var run = scopedRun(trusted, project, id);
        if (!run.requestedBy().issuer().equals(trusted.subject().issuer()) || !run.requestedBy().subject().equals(trusted.subject().subject()))
            throw new SecurityException("only the requester may recover a run");
        boolean recovered = store.failStale(id, 660);
        return ApiResponse.success(new RecoveryResult(recovered, scopedRun(trusted, project, id)));
    }

    @GetMapping("/ai-runs")
    public ApiResponse<List<AiRun>> recentRuns(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId) {
        var project = project(tenantId, projectId);
        return ApiResponse.success(runs.recentMine(context(auth, project), project));
    }

    @PostMapping("/ai-runs/{id}/reviews")
    public ApiResponse<AiReview> review(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @RequestBody ReviewInput input) {
        var project = project(tenantId, projectId);
        var trusted = context(auth, project);
        scopedRun(trusted, project, id);
        projectAccess.requireAccess(trusted, project, ProjectAction.EDIT_REQUIREMENT);
        if (input.decision() == null) throw new IllegalArgumentException("review decision is required");
        return ApiResponse.success(store.saveReview(id, input.expectedRevision(), input.content(), input.decision(), trusted.subject()));
    }

    private AiRun scopedRun(TrustedRequestContext context, ProjectRef project, UUID id) {
        var run = runs.find(context, id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!project.equals(run.request().project())) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return run;
    }
    private TrustedRequestContext context(JwtAuthenticationToken auth, ProjectRef project) {
        return contexts.create(auth, project.tenantId(), UUID.randomUUID().toString());
    }
    private ProjectRef project(String tenantId, String projectId) {
        return new ProjectRef(new TenantId(tenantId), projectId);
    }
}
