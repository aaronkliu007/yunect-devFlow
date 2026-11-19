package com.yunect.devflow.project.api;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
public record ProjectReleaseVersionEvent(UUID requestId,long revision,String action,String name,LocalDate plannedDate,String status,String issuer,String subject,LocalDateTime createdAt) {}
