package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;

public interface WorkItemAssignmentService {
    WorkItemView assign(TrustedRequestContext actor, ProjectRef project, WorkItemId id, long expectedVersion, SubjectRef assignee);
    List<WorkItemAssignmentEntry> assignmentHistory(TrustedRequestContext actor, ProjectRef project, WorkItemId id);
}
