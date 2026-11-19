package com.yunect.devflow.test.api;
import java.time.LocalDateTime;
import java.util.UUID;
public record TestPlanClosure(UUID requestId, String actorIssuer, String actorSubject, LocalDateTime closedAt) {}
