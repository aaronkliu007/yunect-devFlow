package com.yunect.devflow.project.api;

import com.yunect.devflow.security.api.TenantId;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record ProjectInvitation(ProjectRef project, UUID id, String targetIssuer, String targetSubject, TenantId homeTenant,
                                Set<ProjectAction> permissions, Instant expiresAt, InvitationStatus status) {}
