package com.yunect.devflow.requirement.api;

import com.yunect.devflow.project.api.ProjectRef;
import java.util.Objects;
import java.util.UUID;

public record RequirementVersion(UUID id, ProjectRef project, long version, String title, String description) {
    public RequirementVersion {
        Objects.requireNonNull(id); Objects.requireNonNull(project); Objects.requireNonNull(description);
        if (version < 1 || title == null || title.isBlank()) throw new IllegalArgumentException("version and title are required");
    }
}
