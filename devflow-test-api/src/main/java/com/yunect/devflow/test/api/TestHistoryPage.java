package com.yunect.devflow.test.api;
import java.util.List;
public record TestHistoryPage<T>(List<T> items, String nextCursor) {
    public TestHistoryPage { items = List.copyOf(items); }
}
