package com.yunect.devflow.baseline.api;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
public record BaselineAdjustment(long sequence,UUID changeId,BigDecimal deltaPersonDays,String approvalReference,String reason,String actorIssuer,String actorSubject,LocalDateTime createdAt) {}
