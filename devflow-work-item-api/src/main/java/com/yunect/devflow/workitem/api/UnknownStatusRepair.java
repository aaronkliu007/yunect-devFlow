package com.yunect.devflow.workitem.api;

import java.time.LocalDateTime;
import java.util.UUID;

public record UnknownStatusRepair(UUID requestId, String oldStatus, WorkItemStatus newStatus,
        String reason, String actorIssuer, String actorSubject, long resultVersion, LocalDateTime createdAt) {}
