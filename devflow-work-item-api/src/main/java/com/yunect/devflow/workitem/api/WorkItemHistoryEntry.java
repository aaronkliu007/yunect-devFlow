package com.yunect.devflow.workitem.api;

import java.time.Instant;

public record WorkItemHistoryEntry(long version, WorkItemStatus from, WorkItemStatus to, String actorIssuer, String actorSubject, Instant occurredAt, String reason) {}
