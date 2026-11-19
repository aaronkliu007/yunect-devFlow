package com.yunect.devflow.time.api;
import java.math.BigDecimal;
import java.util.UUID;
public record TimeEntrySummaryItem(UUID workItemId, long entryCount, BigDecimal hours) {}
