package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.RequirementVersion;
import com.yunect.devflow.requirement.api.RequirementPage;
import com.yunect.devflow.requirement.api.RequirementHistoryPage;
import com.yunect.devflow.requirement.api.RequirementConclusionPage;
import com.yunect.devflow.requirement.api.RequirementManagementPort;
import com.yunect.devflow.security.api.TenantId;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/requirements")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true'")
public final class RequirementController {
    private final ProjectContextFactory contexts;
    private final RequirementManagementPort requirements;
    public RequirementController(ProjectContextFactory contexts, RequirementManagementPort requirements) { this.contexts = contexts; this.requirements = requirements; }
    public record Input(UUID id, String title, String description) {}
    public record RevisionInput(long expectedVersion, String title, String description) {}
    @GetMapping("/public-numbers") public ApiResponse<java.util.Map<UUID,Long>> publicNumbers(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam List<UUID> ids) {var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(requirements.publicNumbers(contexts.forProject(auth,project),project,ids));}
    @GetMapping("/{id}") public ApiResponse<RequirementVersion> current(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id) {var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(requirements.getCurrent(contexts.forProject(auth,project),project,id));}
    @GetMapping("/{id}/public-number") public ApiResponse<Long> publicNumber(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id) {var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(requirements.publicNumber(contexts.forProject(auth,project),project,id));}
    @PostMapping public ApiResponse<RequirementVersion> create(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @RequestBody Input input) {
        if (input.title() == null || input.description() == null) throw new IllegalArgumentException("title and description required");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(requirements.create(contexts.forProject(auth, project), input.id() == null ? UUID.randomUUID() : input.id(), project, input.title(), input.description()));
    }
    @GetMapping public ApiResponse<List<RequirementVersion>> list(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(requirements.list(contexts.forProject(auth, project), project));
    }
    @GetMapping("/page") public ApiResponse<RequirementPage> page(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId,
            @RequestParam(required = false) String after, @RequestParam(defaultValue = "100") int limit, @RequestParam(defaultValue = "") String keyword) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(requirements.searchPage(contexts.forProject(auth, project), project, after, limit, keyword));
    }
    @PutMapping("/{id}") public ApiResponse<RequirementVersion> revise(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @RequestBody RevisionInput input) {
        if (input.expectedVersion() < 1 || input.title() == null || input.description() == null) throw new IllegalArgumentException("invalid version or content");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(requirements.revise(contexts.forProject(auth, project), id, project, input.expectedVersion(), input.title(), input.description()));
    }
    public record ConclusionInput(UUID requestId, long expectedVersion, String body, String source) {}
    @PostMapping("/{id}/conclusions") public ApiResponse<RequirementVersion> appendConclusion(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id, @RequestBody ConclusionInput input) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(requirements.appendConclusion(contexts.forProject(auth, project), project, id, input.expectedVersion(), input.body(), input.source() == null ? "" : input.source(), input.requestId()));
    }
    @GetMapping("/{id}/conclusions") public ApiResponse<RequirementConclusionPage> conclusions(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id, @RequestParam(required = false) Long before, @RequestParam(defaultValue = "100") int limit) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(requirements.conclusions(contexts.forProject(auth, project), project, id, before, limit));
    }
    @GetMapping("/{id}/versions") public ApiResponse<List<RequirementVersion>> history(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(requirements.history(contexts.forProject(auth, project), project, id));
    }
    @GetMapping("/{id}/versions/page") public ApiResponse<RequirementHistoryPage> historyPage(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @RequestParam(required = false) Long before, @RequestParam(defaultValue = "100") int limit) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(requirements.historyPage(contexts.forProject(auth, project), project, id, before, limit));
    }
    @GetMapping("/{id}/versions/{version}") public ApiResponse<RequirementVersion> version(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @PathVariable UUID id, @PathVariable long version) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(requirements.getVersion(contexts.forProject(auth, project), project, id, version));
    }
}
