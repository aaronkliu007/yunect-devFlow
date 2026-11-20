package com.yunect.devflow.workitem.api;
import java.util.List;
public record WorkItemIterationSummary(List<Entry> items) {
 public WorkItemIterationSummary { items=List.copyOf(items); }
 public record Entry(String type,String status,long count) {}
}
