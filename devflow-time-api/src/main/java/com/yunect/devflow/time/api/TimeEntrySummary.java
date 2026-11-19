package com.yunect.devflow.time.api;
import java.math.BigDecimal;
import java.util.List;
public record TimeEntrySummary(long entryCount, BigDecimal hours, List<TimeEntrySummaryPerson> people, List<TimeEntrySummaryItem> workItems, List<TimeEntrySummaryActivity> activities) {}
