package com.yunect.devflow.workitem.api;
import java.math.BigDecimal;
import java.time.Instant;
public record WorkItemEstimateHistoryEntry(long version, BigDecimal previousHours, BigDecimal currentHours, String actorIssuer, String actorSubject, Instant occurredAt) {}
