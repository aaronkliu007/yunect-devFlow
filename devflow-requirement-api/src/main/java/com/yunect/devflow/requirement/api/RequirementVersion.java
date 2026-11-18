package com.yunect.devflow.requirement.api;

import com.yunect.devflow.project.api.ProjectRef;
import java.util.Objects;
import java.util.UUID;
import java.nio.charset.StandardCharsets;

public record RequirementVersion(UUID id, ProjectRef project, long version, String title, String description) {
    public RequirementVersion {
        Objects.requireNonNull(id); Objects.requireNonNull(project); Objects.requireNonNull(description);
        if (version < 1 || title == null || title.isBlank() || title.length() > 255 || description.getBytes(StandardCharsets.UTF_8).length > 262144)
            throw new IllegalArgumentException("invalid requirement version or content size");
    }
}
