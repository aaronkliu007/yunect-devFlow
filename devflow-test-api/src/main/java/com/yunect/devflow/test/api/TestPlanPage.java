package com.yunect.devflow.test.api;
import java.util.List;
import java.util.UUID;
public record TestPlanPage(List<TestPlan> items, UUID nextCursor) { public TestPlanPage { items=List.copyOf(items); } }
