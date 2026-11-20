package com.yunect.devflow.project.api;
import java.util.List;
import java.util.UUID;
public record ProjectIterationPage(List<ProjectIteration> items,UUID nextCursor) { public ProjectIterationPage { items=List.copyOf(items); } }
