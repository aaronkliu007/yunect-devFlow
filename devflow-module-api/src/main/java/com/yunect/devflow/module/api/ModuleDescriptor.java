package com.yunect.devflow.module.api;

import java.util.Objects;
import java.util.Set;

public record ModuleDescriptor(String id, ApiVersion apiVersion, Set<ModuleRequirement> requirements) {

    public ModuleDescriptor {
        id = requireText(id, "id");
        apiVersion = Objects.requireNonNull(apiVersion, "apiVersion must not be null");
        requirements = Set.copyOf(Objects.requireNonNull(requirements, "requirements must not be null"));
    }

    private static String requireText(String value, String field) {
        Objects.requireNonNull(value, field + " must not be null");
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }
}

