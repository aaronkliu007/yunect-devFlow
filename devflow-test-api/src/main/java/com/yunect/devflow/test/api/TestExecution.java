package com.yunect.devflow.test.api;
import java.util.UUID;
import java.time.LocalDateTime;
public record TestExecution(UUID id, UUID caseId, long caseVersion, String result, String notes, String actorIssuer, String actorSubject, LocalDateTime executedAt) {}
