package com.yunect.devflow.project.api;

import java.time.Instant;

public record ProjectInvitationEvent(String type, String actorIssuer, String actorSubject, Instant occurredAt) {}
