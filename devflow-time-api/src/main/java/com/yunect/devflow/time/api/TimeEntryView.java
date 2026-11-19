package com.yunect.devflow.time.api;

import com.yunect.devflow.workitem.api.WorkItemId;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record TimeEntryView(UUID id, WorkItemId workItemId, LocalDate workDate, BigDecimal hours, String activity, String description, long version, boolean voided) {}
