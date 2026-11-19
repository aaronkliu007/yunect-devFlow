package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;

import java.util.Objects;

public record CreateWorkItemCommand(ProjectRef project, String title, WorkItemType type) {

    public CreateWorkItemCommand(ProjectRef project, String title) { this(project, title, WorkItemType.TASK); }

    public CreateWorkItemCommand {
        project = Objects.requireNonNull(project, "project must not be null");
        type = Objects.requireNonNull(type, "type must not be null");
        Objects.requireNonNull(title, "title must not be null");
        title = title.strip();
        if (title.isEmpty()) {
            throw new IllegalArgumentException("title must not be blank");
        }
    }
}

