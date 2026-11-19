package com.yunect.devflow.project.api;

import java.util.Objects;
import java.util.UUID;

public record ProjectInvitationCursor(String ownerTenant, String projectId, UUID id) {
    public ProjectInvitationCursor {
        if (ownerTenant == null || ownerTenant.isBlank() || ownerTenant.length() > 64 || projectId == null || !projectId.matches("[a-z0-9][a-z0-9_-]{0,127}"))
            throw new IllegalArgumentException("invalid invitation cursor");
        Objects.requireNonNull(id, "invitation id");
    }
}
