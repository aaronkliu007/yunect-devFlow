package com.yunect.devflow.project.api;

import com.yunect.devflow.security.api.TenantId;

import java.util.Objects;

public record ProjectRef(TenantId tenantId, String localId) {

    public ProjectRef {
        tenantId = Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(localId, "localId must not be null");
        if (localId.isBlank()) {
            throw new IllegalArgumentException("localId must not be blank");
        }
    }

    @Override
    public String toString() {
        return tenantId + ":" + localId;
    }
}

