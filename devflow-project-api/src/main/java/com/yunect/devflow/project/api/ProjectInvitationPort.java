package com.yunect.devflow.project.api;

import com.yunect.devflow.security.api.*;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface ProjectInvitationPort {
    ProjectInvitation invite(TrustedRequestContext manager, ProjectRef project, UUID id, SubjectRef target, TenantId homeTenant, Set<ProjectAction> permissions, Instant expiresAt);
    ProjectInvitation accept(TrustedRequestContext recipient, ProjectRef project, UUID id);
    void revoke(TrustedRequestContext manager, ProjectRef project, UUID id);
    List<ProjectInvitation> incoming(TrustedRequestContext recipient, TenantId homeTenant);
    ProjectInvitationPage incomingPage(TrustedRequestContext recipient, TenantId homeTenant, ProjectInvitationCursor after, int limit);
    List<ProjectInvitation> managed(TrustedRequestContext manager, ProjectRef project);
    ProjectManagedInvitationPage managedPage(TrustedRequestContext manager,ProjectRef project,ProjectManagedInvitationCursor after,int limit);
    List<ProjectInvitationEvent> history(TrustedRequestContext manager, ProjectRef project, UUID id);
}
