package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;

public interface WorkItemStatusService {
    WorkItemView transition(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, WorkItemStatus next);
    WorkItemView transition(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, WorkItemStatus next, String reason);
    List<WorkItemHistoryEntry> history(TrustedRequestContext context, ProjectRef project, WorkItemId id);
    List<WorkItemStatusActivity> recentStatusChanges(TrustedRequestContext context, ProjectRef project, int limit);
    WorkItemView verifyDefect(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, DefectVerificationResult result, String notes);
    List<DefectVerification> defectVerifications(TrustedRequestContext context, ProjectRef project, WorkItemId id);
    WorkItemView submitDefectForVerification(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, com.yunect.devflow.security.api.SubjectRef reviewer);
}
