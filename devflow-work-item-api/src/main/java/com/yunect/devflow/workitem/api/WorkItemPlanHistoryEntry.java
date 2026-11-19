package com.yunect.devflow.workitem.api;
import java.time.Instant;
public record WorkItemPlanHistoryEntry(long version, WorkItemPlan previous, WorkItemPlan current, String actorIssuer, String actorSubject, Instant occurredAt) {}
