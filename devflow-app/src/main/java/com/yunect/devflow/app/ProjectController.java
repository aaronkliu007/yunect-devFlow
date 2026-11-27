package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects")
@ConditionalOnProperty(prefix = "devflow.project.api", name = "enabled", havingValue = "true")
public final class ProjectController {
    private final OidcContextFactory contexts;
    private final ProjectContextFactory projectContexts;
    private final ProjectDirectoryPort projects;
    private final ProjectAccessPort access;
    public ProjectController(OidcContextFactory contexts, ProjectContextFactory projectContexts, ProjectDirectoryPort projects, ProjectAccessPort access) { this.contexts = contexts; this.projectContexts = projectContexts; this.projects = projects; this.access = access; }
    public record CreateInput(String projectId, String name) {}
    public record PermissionsInput(String issuer, String subject, Set<ProjectAction> permissions, Long expectedRevision) {}
    public record MemberInput(String issuer, String subject) {}
    @GetMapping("/{projectId}/members/granted") public ApiResponse<ProjectGrantedMemberPage> grantedMembers(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(required=false) String afterIssuer,@RequestParam(required=false) String afterSubject,@RequestParam(defaultValue="50") int limit) {
        if((afterIssuer==null)!=(afterSubject==null))throw new IllegalArgumentException("complete member cursor required");
        var project=new ProjectRef(new TenantId(tenantId),projectId);var cursor=afterIssuer==null?null:new ProjectMemberCursor(afterIssuer,afterSubject);
        return ApiResponse.success(projects.grantedMembers(projectContexts.forProject(auth,project),project,cursor,limit));
    }
    @GetMapping("/{projectId}/members/choices") public ApiResponse<ProjectMemberChoices> members(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @RequestParam(defaultValue = "") String query, @RequestParam(required = false) String purpose) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        if (purpose != null && !Set.of("verification", "testing", "requirement-acceptance", "work-item-return").contains(purpose)) throw new IllegalArgumentException("invalid member choice purpose");
        var context = projectContexts.forProject(auth, project);
        return ApiResponse.success("work-item-return".equals(purpose) ? projects.searchMembersForWorkItemReturn(context, project, query) : purpose == null ? projects.searchMembers(context, project, query) : "testing".equals(purpose) ? projects.searchMembersForTesting(context, project, query) : "requirement-acceptance".equals(purpose) ? projects.searchMembersForRequirementAcceptance(context, project, query) : projects.searchMembersForVerification(context, project, query));
    }
    @GetMapping("/{projectId}/my-permissions") public ApiResponse<Set<ProjectAction>> myPermissions(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        var context = projectContexts.forProject(auth, project);
        access.requireAccess(context, project, ProjectAction.VIEW);
        var result = EnumSet.noneOf(ProjectAction.class);
        for (var action : ProjectAction.values()) {
            try { access.requireAccess(context, project, action); result.add(action); }
            catch (ProjectAccessDeniedException denied) { /* The caller does not have this action. */ }
        }
        access.requireAccess(context, project, ProjectAction.VIEW);
        return ApiResponse.success(result);
    }
    @GetMapping("/{projectId}/summary") public ApiResponse<ProjectSummary> summary(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(projects.get(projectContexts.forProject(auth, project), project));
    }
    @GetMapping public ApiResponse<List<ProjectSummary>> list(JwtAuthenticationToken auth, @PathVariable String tenantId) {
        var tenant = new TenantId(tenantId);
        return ApiResponse.success(projects.list(contexts.create(auth, tenant, UUID.randomUUID().toString()), tenant));
    }
    @GetMapping("/page") public ApiResponse<ProjectPage> page(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @RequestParam(required = false) String after, @RequestParam(defaultValue = "100") int limit) {
        var tenant = new TenantId(tenantId);
        return ApiResponse.success(projects.listPage(contexts.create(auth, tenant, UUID.randomUUID().toString()), tenant, after, limit));
    }
    @PostMapping public ApiResponse<ProjectSummary> create(JwtAuthenticationToken auth, @PathVariable String tenantId, @RequestBody CreateInput input) {
        if (input.projectId() == null || input.name() == null) throw new IllegalArgumentException("project identifier and name required");
        var tenant = new TenantId(tenantId);
        return ApiResponse.success(projects.create(contexts.create(auth, tenant, UUID.randomUUID().toString()), new ProjectRef(tenant, input.projectId()), input.name()));
    }
    @PostMapping("/{projectId}/members/permissions/query") public ApiResponse<ProjectMemberPermissions> queryPermissions(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @RequestBody MemberInput input) {
        if (input.issuer() == null || input.subject() == null) throw new IllegalArgumentException("member required");
        var tenant = new TenantId(tenantId);
        var project = new ProjectRef(tenant, projectId);
        return ApiResponse.success(projects.memberPermissions(projectContexts.forProject(auth, project), project, new SubjectRef(input.issuer(), input.subject(), true)));
    }
    @PutMapping("/{projectId}/members/permissions") public ApiResponse<ProjectMemberPermissions> permissions(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @RequestBody PermissionsInput input) {
        if (input.issuer() == null || input.subject() == null || input.permissions() == null || input.expectedRevision() == null || input.permissions().stream().anyMatch(Objects::isNull))
            throw new IllegalArgumentException("member and permissions required");
        var tenant = new TenantId(tenantId);
        var project = new ProjectRef(tenant, projectId);
        return ApiResponse.success(projects.replacePermissions(projectContexts.forProject(auth, project), project,
                new SubjectRef(input.issuer(), input.subject(), true), input.permissions(), input.expectedRevision()));
    }
    @GetMapping("/{projectId}/permission-history") public ApiResponse<List<ProjectPermissionChange>> history(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId) {
        var tenant = new TenantId(tenantId);
        var project = new ProjectRef(tenant, projectId);
        return ApiResponse.success(projects.history(projectContexts.forProject(auth, project), project));
    }
}
