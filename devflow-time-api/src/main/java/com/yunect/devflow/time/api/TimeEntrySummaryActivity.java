package com.yunect.devflow.time.api;
import java.math.BigDecimal;
public record TimeEntrySummaryActivity(String activity, long entryCount, BigDecimal hours) {}
