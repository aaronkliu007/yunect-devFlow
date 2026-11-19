package com.yunect.devflow.project.api;
import java.util.List;
public record ProjectReleaseVersionHistoryPage(List<ProjectReleaseVersionEvent> items,Long nextCursor) {public ProjectReleaseVersionHistoryPage{items=List.copyOf(items);}}
