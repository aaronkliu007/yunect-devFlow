package com.yunect.devflow.workitem.api;

import com.yunect.devflow.security.api.SubjectRef;
import java.time.LocalDate;
import java.util.Objects;

/** Immutable fields supplied when a standalone work item is created. */
public record StandaloneInitialWorkItemPlan(CreateWorkItemCommand command, SubjectRef assignee, LocalDate startDate, LocalDate dueDate, WorkItemPriority priority, WorkItemDetailsService.Severity severity) {
    public StandaloneInitialWorkItemPlan(CreateWorkItemCommand command, SubjectRef assignee, LocalDate startDate, LocalDate dueDate, WorkItemPriority priority) { this(command,assignee,startDate,dueDate,priority,null); }
    public StandaloneInitialWorkItemPlan(CreateWorkItemCommand command, SubjectRef assignee, LocalDate startDate, LocalDate dueDate) { this(command, assignee, startDate, dueDate, WorkItemPriority.NORMAL); }
    public StandaloneInitialWorkItemPlan {
        Objects.requireNonNull(command);
        Objects.requireNonNull(priority);
        if (severity != null && command.type() != WorkItemType.DEFECT) throw new IllegalArgumentException("severity requires defect");
        new WorkItemPlan(command.title(), priority, startDate, dueDate);
        if (assignee != null && (!assignee.active() || assignee.issuer().length() > 255 || assignee.subject().length() > 255))
            throw new IllegalArgumentException("invalid assignee");
    }
}
