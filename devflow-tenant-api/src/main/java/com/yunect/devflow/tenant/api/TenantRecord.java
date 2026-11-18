package com.yunect.devflow.tenant.api;

import com.yunect.devflow.security.api.TenantId;

import java.time.Instant;
import java.util.Objects;

public record TenantRecord(
        TenantId id,
        String displayName,
        TenantStatus status,
        Instant createdAt,
        Instant updatedAt) {

    public TenantRecord {
        id = Objects.requireNonNull(id, "id must not be null");
        displayName = Objects.requireNonNull(displayName, "displayName must not be null");
        status = Objects.requireNonNull(status, "status must not be null");
        createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
        updatedAt = Objects.requireNonNull(updatedAt, "updatedAt must not be null");
    }
}
