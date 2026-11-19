package com.yunect.devflow.project.api;
import java.util.List;
import java.util.UUID;
public record ProjectReleaseVersionPage(List<ProjectReleaseVersion> items,UUID nextCursor) {public ProjectReleaseVersionPage{items=List.copyOf(items);}}
