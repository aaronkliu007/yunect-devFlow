package com.yunect.devflow.test.api;
import java.util.List;
import java.util.UUID;
public record TestCasePage(List<TestCaseVersion> items, UUID nextCursor) {
    public TestCasePage { items = List.copyOf(items); }
}
