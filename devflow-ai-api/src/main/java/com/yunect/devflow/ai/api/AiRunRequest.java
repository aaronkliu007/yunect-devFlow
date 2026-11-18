package com.yunect.devflow.ai.api;

import com.yunect.devflow.project.api.ProjectRef;
import java.util.List;
import java.util.Objects;

public record AiRunRequest(ProjectRef project, String skillId, List<SourceReference> sources) {
    public AiRunRequest {
        Objects.requireNonNull(project, "project is required");
        if (skillId == null || skillId.isBlank()) throw new IllegalArgumentException("skillId is required");
        if (sources == null || sources.isEmpty()) throw new IllegalArgumentException("at least one source is required");
        sources = List.copyOf(sources);
    }
}
