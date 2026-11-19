package com.yunect.devflow.time.api;

import com.yunect.devflow.workitem.api.WorkItemId;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** A request to record one person's work on one work item. */
public record TimeEntryCommand(UUID id, WorkItemId workItemId, LocalDate workDate, BigDecimal hours, String activity, String description) {
    public TimeEntryCommand {
        if (id == null || workItemId == null || workDate == null || hours == null) throw new IllegalArgumentException("id, item, date and hours are required");
        if (hours.signum() <= 0 || hours.compareTo(new BigDecimal("24")) > 0 || hours.stripTrailingZeros().scale() > 2) throw new IllegalArgumentException("hours must be positive, at most 24, and have at most two decimal places");
        if (activity == null || activity.isBlank() || activity.strip().length() > 80) throw new IllegalArgumentException("activity required");
        activity = activity.strip();
        description = description == null ? "" : description.strip();
        if (description.length() > 1000) throw new IllegalArgumentException("description is too long");
    }
}
