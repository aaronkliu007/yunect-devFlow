package com.yunect.devflow.requirement.api;
import java.time.Instant;
import java.util.UUID;
public record RequirementStatusActivity(UUID id, long version, String title, long revision, String from, String to, String actorSubject, Instant occurredAt, String actorIssuer) {}
