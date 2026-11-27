package com.yunect.devflow.project.api;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
public record ProjectMilestoneEvent(UUID requestId,long revision,String name,LocalDate plannedDate,String status,String actorIssuer,String actorSubject,LocalDateTime createdAt) {}
