package com.yunect.devflow.workitem.api;

import java.time.Instant;

public record WorkItemAssignmentEntry(long version, String oldIssuer, String oldSubject, String newIssuer,
                                      String newSubject, String actorIssuer, String actorSubject, Instant occurredAt) {}
