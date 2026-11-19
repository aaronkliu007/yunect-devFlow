package com.yunect.devflow.requirement.api;
import java.time.LocalDateTime;
import java.util.UUID;
public record RequirementTargetVersionEvent(UUID requestId,long revision,UUID oldTargetId,Long oldTargetRevision,String oldTargetName,UUID targetId,Long targetRevision,String targetName,String issuer,String subject,LocalDateTime createdAt) {}
