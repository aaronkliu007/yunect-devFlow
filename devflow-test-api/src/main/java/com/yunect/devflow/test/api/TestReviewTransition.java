package com.yunect.devflow.test.api;
import java.time.LocalDateTime;
import java.util.UUID;
public record TestReviewTransition(UUID requestId, UUID reviewId, String action, UUID newReviewId, String actorIssuer, String actorSubject, String reason, LocalDateTime createdAt) {}
