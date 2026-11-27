package com.yunect.devflow.requirement.api;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
public record RequirementChange(UUID id,UUID requirementId,long requirementVersion,String description,String approvalReference,BigDecimal deltaPersonDays,String status,boolean baselinePosted,String creatorIssuer,String creatorSubject,String confirmerIssuer,String confirmerSubject,LocalDateTime createdAt,LocalDateTime confirmedAt,String postedIssuer,String postedSubject,LocalDateTime postedAt,String cancelReason,String cancelIssuer,String cancelSubject,LocalDateTime cancelledAt,String completeNote,String completeIssuer,String completeSubject,LocalDateTime completedAt) {}
