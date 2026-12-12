package com.yunect.devflow.design.api;
import java.util.UUID;
public record DesignReviewDisposition(UUID reviewId,long revision,boolean handled) {}
