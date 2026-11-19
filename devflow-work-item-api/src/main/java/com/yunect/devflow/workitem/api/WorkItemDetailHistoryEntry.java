package com.yunect.devflow.workitem.api;

import java.time.Instant;

public record WorkItemDetailHistoryEntry(long version, WorkItemDetails previous, WorkItemDetails current,
                                         String actorIssuer, String actorSubject, Instant occurredAt) {}
