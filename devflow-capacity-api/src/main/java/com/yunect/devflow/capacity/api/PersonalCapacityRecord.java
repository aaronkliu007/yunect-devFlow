package com.yunect.devflow.capacity.api;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
public record PersonalCapacityRecord(LocalDate date,long version,UUID requestId,BigDecimal standardHours,BigDecimal leaveHours,BigDecimal overtimeHours,String note,LocalDateTime recordedAt) {}
