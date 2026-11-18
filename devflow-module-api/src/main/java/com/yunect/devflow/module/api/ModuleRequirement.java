package com.yunect.devflow.module.api;

import java.util.Objects;

public record ModuleRequirement(String moduleId, int requiredApiMajor) {

    public ModuleRequirement {
        moduleId = requireText(moduleId, "moduleId");
        if (requiredApiMajor < 0) {
            throw new IllegalArgumentException("requiredApiMajor must be non-negative");
        }
    }

    private static String requireText(String value, String field) {
        Objects.requireNonNull(value, field + " must not be null");
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }
}

