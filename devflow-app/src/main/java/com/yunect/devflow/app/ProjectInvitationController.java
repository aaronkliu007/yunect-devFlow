package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import java.time.Instant;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants")
@ConditionalOnProperty(prefix = "devflow.project.api", name = "enabled", havingValue = "true")
public final class ProjectInvitationController {
    private final OidcContextFactory identities;
    private final ProjectContextFactory contexts;
    private final ProjectInvitationPort invitations;
    public ProjectInvitationController(OidcContextFactory identities, ProjectContextFactory contexts, ProjectInvitationPort invitations) {
        this.identities = identities; this.contexts = contexts; this.invitations = invitations;
    }
    public record InviteInput(UUID id, String issuer, String subject, String homeTenant, Set<ProjectAction> permissions, Instant expiresAt) {}
    @PostMapping("/{tenantId}/projects/{projectId}/invitations") public ApiResponse<ProjectInvitation> invite(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @RequestBody InviteInput input) {
        if (input.id() == null || input.issuer() == null || input.subject() == null || input.homeTenant() == null || input.expiresAt() == null
                || input.permissions() == null || input.permissions().stream().anyMatch(Objects::isNull)) throw new IllegalArgumentException("invitation fields required");
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(invitations.invite(contexts.forProject(auth, project), project, input.id(), new SubjectRef(input.issuer(), input.subject(), true),
                new TenantId(input.homeTenant()), input.permissions(), input.expiresAt()));
    }
    @GetMapping("/{tenantId}/projects/{projectId}/invitations") public ApiResponse<List<ProjectInvitation>> managed(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(invitations.managed(contexts.forProject(auth, project), project));
    }
    @GetMapping("/{tenantId}/projects/{projectId}/invitations/managed-page") public ApiResponse<ProjectManagedInvitationPage> managedPage(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(required=false) java.time.LocalDateTime beforeCreated,@RequestParam(required=false) UUID beforeId,@RequestParam(defaultValue="50") int limit) {
        if((beforeCreated==null)!=(beforeId==null))throw new IllegalArgumentException("complete invitation cursor required");var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(invitations.managedPage(contexts.forProject(auth,project),project,beforeCreated==null?null:new ProjectManagedInvitationCursor(beforeCreated,beforeId),limit));
    }
    @PostMapping("/{tenantId}/projects/{projectId}/invitations/{id}/revoke") public ApiResponse<Boolean> revoke(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        invitations.revoke(contexts.forProject(auth, project), project, id); return ApiResponse.success(true);
    }
    @GetMapping("/{tenantId}/projects/{projectId}/invitations/{id}/history") public ApiResponse<List<ProjectInvitationEvent>> history(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @PathVariable UUID id) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(invitations.history(contexts.forProject(auth, project), project, id));
    }
    @GetMapping("/{homeTenant}/invitations") public ApiResponse<List<ProjectInvitation>> incoming(JwtAuthenticationToken auth, @PathVariable String homeTenant) {
        var home = new TenantId(homeTenant);
        return ApiResponse.success(invitations.incoming(identities.create(auth, home, UUID.randomUUID().toString()), home));
    }
    @GetMapping("/{homeTenant}/invitations/page") public ApiResponse<ProjectInvitationPage> incomingPage(JwtAuthenticationToken auth, @PathVariable String homeTenant,
            @RequestParam(required = false) String afterTenant, @RequestParam(required = false) String afterProject,
            @RequestParam(required = false) UUID afterId, @RequestParam(defaultValue = "100") int limit) {
        boolean supplied = afterTenant != null || afterProject != null || afterId != null;
        if (supplied && (afterTenant == null || afterProject == null || afterId == null)) throw new IllegalArgumentException("incomplete invitation cursor");
        var home = new TenantId(homeTenant);
        var cursor = supplied ? new ProjectInvitationCursor(afterTenant, afterProject, afterId) : null;
        return ApiResponse.success(invitations.incomingPage(identities.create(auth, home, UUID.randomUUID().toString()), home, cursor, limit));
    }
    @PostMapping("/{homeTenant}/invitations/{ownerTenant}/{projectId}/{id}/accept") public ApiResponse<ProjectInvitation> accept(JwtAuthenticationToken auth,
            @PathVariable String homeTenant, @PathVariable String ownerTenant, @PathVariable String projectId, @PathVariable UUID id) {
        var home = new TenantId(homeTenant); var project = new ProjectRef(new TenantId(ownerTenant), projectId);
        return ApiResponse.success(invitations.accept(identities.create(auth, home, UUID.randomUUID().toString()), project, id));
    }
}
