package com.yunect.devflow.security.api;

import java.util.Objects;

public record TenantId(String value) {

    public TenantId {
        value = requireText(value, "tenant id");
    }

    private static String requireText(String value, String field) {
        Objects.requireNonNull(value, field + " must not be null");
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }

    @Override
    public String toString() {
        return value;
    }
}

