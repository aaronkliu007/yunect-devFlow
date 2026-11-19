package com.yunect.devflow.design.api;
import java.time.LocalDateTime;
import java.util.UUID;
public record DesignReview(UUID id,UUID artifactId,long artifactVersion,String title,UUID requirementId,long requirementVersion,String reviewerIssuer,String reviewerSubject,String status,String decision,String notes,LocalDateTime createdAt,LocalDateTime completedAt) {}
