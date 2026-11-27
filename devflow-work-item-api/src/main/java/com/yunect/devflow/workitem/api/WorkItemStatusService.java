package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;

public interface WorkItemStatusService {
    default UnknownStatusRepair repairUnknownStatus(com.yunect.devflow.security.api.TrustedRequestContext context, com.yunect.devflow.project.api.ProjectRef project, WorkItemId item, long expectedVersion, String expectedRawStatus, WorkItemStatus target, String reason, java.util.UUID requestId) { throw new UnsupportedOperationException("status repair unavailable"); }
    default UnknownStatusRepairPage unknownStatusRepairHistory(com.yunect.devflow.security.api.TrustedRequestContext context, com.yunect.devflow.project.api.ProjectRef project, WorkItemId item, Long before, int limit) { throw new UnsupportedOperationException("status repair history unavailable"); }
    WorkItemView transition(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, WorkItemStatus next);
    WorkItemView transition(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, WorkItemStatus next, String reason);
    WorkItemView transition(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, WorkItemStatus next, String reason, java.util.UUID requestId);
    List<WorkItemHistoryEntry> history(TrustedRequestContext context, ProjectRef project, WorkItemId id);
    List<WorkItemStatusActivity> recentStatusChanges(TrustedRequestContext context, ProjectRef project, int limit);
    WorkItemView verifyDefect(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, DefectVerificationResult result, String notes);
    List<DefectVerification> defectVerifications(TrustedRequestContext context, ProjectRef project, WorkItemId id);
    WorkItemView submitDefectForVerification(TrustedRequestContext context, ProjectRef project, WorkItemId id, long expectedVersion, com.yunect.devflow.security.api.SubjectRef reviewer);
}
