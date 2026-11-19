package com.yunect.devflow.design.api;
import java.util.List;
import java.util.UUID;
public record DesignReviewPage(List<DesignReview> items,UUID nextCursor){public DesignReviewPage{items=List.copyOf(items);}}
