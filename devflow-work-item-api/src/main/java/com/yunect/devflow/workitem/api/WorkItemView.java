package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;

import java.util.Objects;

public record WorkItemView(WorkItemId id, ProjectRef project, String title, WorkItemStatus status, long version, String assigneeIssuer, String assigneeSubject) {

    public WorkItemView(WorkItemId id, ProjectRef project, String title) { this(id, project, title, WorkItemStatus.TODO, 1); }
    public WorkItemView(WorkItemId id, ProjectRef project, String title, WorkItemStatus status, long version) { this(id, project, title, status, version, null, null); }

    public WorkItemView {
        id = Objects.requireNonNull(id, "id must not be null");
        project = Objects.requireNonNull(project, "project must not be null");
        Objects.requireNonNull(title, "title must not be null");
        Objects.requireNonNull(status, "status must not be null");
        if (version < 1) throw new IllegalArgumentException("version must be positive");
    }
}

