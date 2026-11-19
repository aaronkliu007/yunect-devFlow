package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;

public interface WorkItemStatusService {
    WorkItemView transition(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, WorkItemStatus next);
    WorkItemView transition(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, WorkItemStatus next, String reason);
    List<WorkItemHistoryEntry> history(TrustedRequestContext context, ProjectRef project, WorkItemId id);
}
