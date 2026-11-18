package com.yunect.devflow.ai.api;

import java.time.Instant;
import java.util.UUID;
import com.yunect.devflow.security.api.SubjectRef;

public record AiRun(UUID id, AiRunRequest request, SubjectRef requestedBy, Instant createdAt, AiRunStatus status) {}
