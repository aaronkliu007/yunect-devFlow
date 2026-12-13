package com.yunect.devflow.workitem.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
import java.util.UUID;
import java.time.Instant;

public interface WorkItemDetailsService {
    WorkItemDetailsView details(TrustedRequestContext actor, ProjectRef project, WorkItemId id);
    WorkItemView updateDetails(TrustedRequestContext actor, ProjectRef project, WorkItemId id, long expectedVersion, WorkItemDetails details);
    List<WorkItemDetailHistoryEntry> detailHistory(TrustedRequestContext actor, ProjectRef project, WorkItemId id);
    enum Severity { CRITICAL, MAJOR, NORMAL, MINOR }
    record SeverityState(Severity severity, long revision) {}
    record SeverityChange(long revision, Severity previous, Severity current, String actorIssuer, String actorSubject, Instant occurredAt) {}
    default SeverityState severity(TrustedRequestContext actor, ProjectRef project, WorkItemId id) { throw new UnsupportedOperationException("severity unavailable"); }
    default SeverityState setSeverity(TrustedRequestContext actor, ProjectRef project, WorkItemId id, long expectedRevision, UUID requestId, Severity value) { throw new UnsupportedOperationException("severity unavailable"); }
    default List<SeverityChange> severityHistory(TrustedRequestContext actor, ProjectRef project, WorkItemId id) { throw new UnsupportedOperationException("severity unavailable"); }
}
