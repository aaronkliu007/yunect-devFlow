package com.yunect.devflow.security.api;

import java.util.Objects;

public record TrustedRequestContext(SubjectRef subject, TenantId tenantId, String requestId) {

    public TrustedRequestContext {
        subject = Objects.requireNonNull(subject, "subject must not be null");
        tenantId = Objects.requireNonNull(tenantId, "tenantId must not be null");
        requestId = requireText(requestId, "requestId");
    }

    private static String requireText(String value, String field) {
        Objects.requireNonNull(value, field + " must not be null");
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }
}

