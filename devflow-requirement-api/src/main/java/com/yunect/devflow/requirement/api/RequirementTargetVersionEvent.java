package com.yunect.devflow.requirement.api;
import java.time.LocalDateTime;
import java.util.UUID;
public record RequirementTargetVersionEvent(UUID requestId,long revision,UUID oldTargetId,Long oldTargetRevision,UUID targetId,Long targetRevision,String issuer,String subject,LocalDateTime createdAt) {}
