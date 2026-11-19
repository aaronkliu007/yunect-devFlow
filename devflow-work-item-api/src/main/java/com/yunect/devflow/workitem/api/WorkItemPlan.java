package com.yunect.devflow.workitem.api;

import java.time.LocalDate;
import java.util.Objects;

public record WorkItemPlan(String title, WorkItemPriority priority, LocalDate startDate, LocalDate dueDate) {
    public WorkItemPlan {
        if (title == null || title.isBlank() || title.strip().length() > 255) throw new IllegalArgumentException("invalid title");
        title = title.strip(); priority = Objects.requireNonNull(priority, "priority required");
        validateDate(startDate);
        validateDate(dueDate);
        if (startDate != null && dueDate != null && dueDate.isBefore(startDate)) throw new IllegalArgumentException("due date before start date");
    }

    private static void validateDate(LocalDate date) {
        if (date != null && (date.isBefore(LocalDate.of(1000, 1, 1)) || date.isAfter(LocalDate.of(9999, 12, 31)))) {
            throw new IllegalArgumentException("date outside supported range");
        }
    }
}
