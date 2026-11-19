package com.yunect.devflow.project.api;

import java.util.List;

public record ProjectPage(List<ProjectSummary> items, String nextCursor) {
    public ProjectPage { items = List.copyOf(items); }
}
