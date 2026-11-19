package com.yunect.devflow.workitem.api;

import java.time.Instant;
import java.util.UUID;

public record WorkItemRequirementLinkEvent(long version, UUID oldRequirementId, Long oldRequirementVersion,
        UUID newRequirementId, Long newRequirementVersion, String actorIssuer, String actorSubject, Instant occurredAt) {}
