package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;

import java.util.Objects;

public record WorkItemView(WorkItemId id, ProjectRef project, String title) {

    public WorkItemView {
        id = Objects.requireNonNull(id, "id must not be null");
        project = Objects.requireNonNull(project, "project must not be null");
        Objects.requireNonNull(title, "title must not be null");
    }
}

