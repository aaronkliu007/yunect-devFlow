package com.yunect.devflow.ai.api;

import com.yunect.devflow.security.api.SubjectRef;
import java.time.Instant;
import java.util.UUID;

public record AiReview(UUID runId, long revision, String content, ReviewDecision decision, SubjectRef reviewer, Instant createdAt) {}
