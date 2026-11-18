package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;

import java.util.Objects;

public record CreateWorkItemCommand(ProjectRef project, String title) {

    public CreateWorkItemCommand {
        project = Objects.requireNonNull(project, "project must not be null");
        Objects.requireNonNull(title, "title must not be null");
        title = title.strip();
        if (title.isEmpty()) {
            throw new IllegalArgumentException("title must not be blank");
        }
    }
}

