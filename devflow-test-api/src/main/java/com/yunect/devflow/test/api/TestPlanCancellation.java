package com.yunect.devflow.test.api;

import java.time.LocalDateTime;
import java.util.UUID;

public record TestPlanCancellation(UUID requestId, String actorIssuer, String actorSubject, String reason, LocalDateTime cancelledAt) {}
