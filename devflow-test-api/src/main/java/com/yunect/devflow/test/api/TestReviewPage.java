package com.yunect.devflow.test.api;
import java.util.List;
import java.util.UUID;
public record TestReviewPage(List<TestReview> items, UUID nextCursor) { public TestReviewPage { items=List.copyOf(items); } }
