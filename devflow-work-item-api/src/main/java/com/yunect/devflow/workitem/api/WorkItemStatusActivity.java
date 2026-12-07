package com.yunect.devflow.workitem.api;

import java.time.Instant;

/** A status transition and the current title of its work item. */
public record WorkItemStatusActivity(WorkItemId itemId, String title, WorkItemType type, long version,
                                     WorkItemStatus from, WorkItemStatus to, String actorSubject, Instant occurredAt, String actorIssuer) {}
