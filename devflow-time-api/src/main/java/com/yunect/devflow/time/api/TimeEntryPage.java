package com.yunect.devflow.time.api;
import java.util.List;
public record TimeEntryPage(List<ProjectTimeEntry> items, String nextCursor) {}
