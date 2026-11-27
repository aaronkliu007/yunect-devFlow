package com.yunect.devflow.baseline.api;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
public record ProjectBaseline(UUID id,BigDecimal initialPersonDays,String approvalReference,String note,String creatorIssuer,String creatorSubject,LocalDateTime createdAt) {}
