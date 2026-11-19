package com.yunect.devflow.test.api;
import java.time.LocalDateTime;
import java.util.UUID;
public record TestAssignmentTransition(UUID requestId, UUID assignmentId, String action, UUID newAssignmentId, String actorIssuer, String actorSubject, String reason, LocalDateTime createdAt) {}
