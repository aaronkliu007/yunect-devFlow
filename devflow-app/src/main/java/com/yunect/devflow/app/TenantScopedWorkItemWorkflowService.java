package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.workitem.api.WorkItemType;
import com.yunect.devflow.workitem.api.WorkItemWorkflowPort;
import com.yunect.devflow.workitem.internal.WorkItemWorkflowConfiguration;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Routes workflow configuration to the same tenant resource as work-item mutations. */
final class TenantScopedWorkItemWorkflowService implements WorkItemWorkflowPort {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;

    TenantScopedWorkItemWorkflowService(TenantModuleDataSources sources, ProjectAccessPort access) {
        this.sources = Objects.requireNonNull(sources);
        this.access = Objects.requireNonNull(access);
    }

    private WorkItemWorkflowConfiguration delegate(TrustedRequestContext actor, ProjectRef project) {
        Objects.requireNonNull(project, "project is required");
        var workSource = sources.require(actor, project.tenantId(), "work-item");
        return new WorkItemWorkflowConfiguration(workSource, access);
    }

    @Override public Snapshot get(TrustedRequestContext actor, ProjectRef project, WorkItemType type) {
        return delegate(actor, project).get(actor, project, type);
    }
    @Override public long update(TrustedRequestContext actor, ProjectRef project, WorkItemType type,
            long expectedRevision, UUID requestId, Set<Edge> edges) {
        return delegate(actor, project).update(actor, project, type, expectedRevision, requestId, edges);
    }
    @Override public List<Event> history(TrustedRequestContext actor, ProjectRef project, WorkItemType type, int limit) {
        return delegate(actor, project).history(actor, project, type, limit);
    }
    @Override public HistoryPage historyPage(TrustedRequestContext actor, ProjectRef project, WorkItemType type, Long before, int limit) {
        return delegate(actor, project).historyPage(actor, project, type, before, limit);
    }
}
