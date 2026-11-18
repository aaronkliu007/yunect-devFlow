package com.yunect.devflow.tenant.api;

import com.yunect.devflow.security.api.TenantId;

import java.util.Objects;

public record RegisterTenantCommand(TenantId id, String displayName) {

    public RegisterTenantCommand {
        id = Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(displayName, "displayName must not be null");
        displayName = displayName.strip();
        if (displayName.isEmpty()) {
            throw new IllegalArgumentException("displayName must not be blank");
        }
    }
}
