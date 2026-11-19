package com.yunect.devflow.test.api;
import java.util.List;
import java.util.UUID;
public record TestAssignmentPage(List<TestAssignment> items, UUID nextCursor) {
    public TestAssignmentPage { items = List.copyOf(items); }
}
