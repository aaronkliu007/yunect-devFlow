package com.yunect.devflow.workitem.api;
import java.time.Instant;
public record DefectVerification(long version, DefectVerificationResult result, String notes, String actorIssuer, String actorSubject, Instant occurredAt) {}
