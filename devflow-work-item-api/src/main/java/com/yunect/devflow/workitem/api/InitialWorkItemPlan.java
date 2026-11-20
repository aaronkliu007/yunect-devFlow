package com.yunect.devflow.workitem.api;

import com.yunect.devflow.security.api.SubjectRef;
import java.time.LocalDate;
import java.util.Objects;

/** The immutable initial fields of a task created by an external workflow. */
public record InitialWorkItemPlan(CreateWorkItemCommand command, SubjectRef assignee, LocalDate startDate, LocalDate dueDate) {
    public InitialWorkItemPlan {
        Objects.requireNonNull(command);
        new WorkItemPlan(command.title(), WorkItemPriority.NORMAL, startDate, dueDate);
        if (assignee != null && (!assignee.active() || assignee.issuer().length() > 255 || assignee.subject().length() > 255))
            throw new IllegalArgumentException("invalid assignee");
    }
}
