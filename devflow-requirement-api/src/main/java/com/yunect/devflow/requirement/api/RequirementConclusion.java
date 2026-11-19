package com.yunect.devflow.requirement.api;

import java.time.LocalDateTime;

public record RequirementConclusion(long version, String body, String source, String actorIssuer, String actorSubject, LocalDateTime occurredAt) {}
