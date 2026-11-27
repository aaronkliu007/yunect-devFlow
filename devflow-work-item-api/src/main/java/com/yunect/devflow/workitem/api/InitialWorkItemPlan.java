package com.yunect.devflow.workitem.api;

import com.yunect.devflow.security.api.SubjectRef;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** The immutable initial fields of a task created by an external workflow. */
public record InitialWorkItemPlan(CreateWorkItemCommand command, SubjectRef assignee, LocalDate startDate, LocalDate dueDate, UUID sourceRequirement, long sourceVersion, WorkItemPriority priority) {
    public InitialWorkItemPlan(CreateWorkItemCommand command, SubjectRef assignee, LocalDate startDate, LocalDate dueDate, UUID sourceRequirement, long sourceVersion) { this(command, assignee, startDate, dueDate, sourceRequirement, sourceVersion, WorkItemPriority.NORMAL); }
    public InitialWorkItemPlan {
        Objects.requireNonNull(command);
        Objects.requireNonNull(sourceRequirement);
        if (sourceVersion < 1) throw new IllegalArgumentException("invalid source version");
        Objects.requireNonNull(priority);
        new WorkItemPlan(command.title(), priority, startDate, dueDate);
        if (assignee != null && (!assignee.active() || assignee.issuer().length() > 255 || assignee.subject().length() > 255))
            throw new IllegalArgumentException("invalid assignee");
    }
}
