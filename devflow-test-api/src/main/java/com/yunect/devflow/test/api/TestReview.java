package com.yunect.devflow.test.api;
import java.time.LocalDateTime;
import java.util.UUID;
public record TestReview(UUID id, UUID caseId, long caseVersion, String title, String reviewerIssuer, String reviewerSubject, String status, String decision, String notes, LocalDateTime createdAt, LocalDateTime completedAt) {}
