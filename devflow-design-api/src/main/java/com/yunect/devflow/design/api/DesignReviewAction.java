package com.yunect.devflow.design.api;
import java.time.LocalDateTime;
import java.util.UUID;
public record DesignReviewAction(UUID requestId,String actionType,String actorIssuer,String actorSubject,String oldIssuer,String oldSubject,String newIssuer,String newSubject,String reason,LocalDateTime createdAt) {}
