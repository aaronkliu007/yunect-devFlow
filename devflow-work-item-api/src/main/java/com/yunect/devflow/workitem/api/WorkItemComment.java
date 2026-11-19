package com.yunect.devflow.workitem.api;

import java.time.Instant;
import java.util.UUID;

public record WorkItemComment(UUID id, String body, String actorIssuer, String actorSubject, Instant createdAt) {}
