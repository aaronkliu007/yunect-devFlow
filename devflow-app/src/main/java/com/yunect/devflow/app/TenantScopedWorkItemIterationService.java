package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.workitem.internal.WorkItemIterationService;
import java.util.*;

final class TenantScopedWorkItemIterationService extends TenantScopedCoreHandoffBase implements WorkItemIterationPort {
    private final ProjectIterationService iterations;
    private final WorkItemQueryService items;
    TenantScopedWorkItemIterationService(TenantModuleDataSources sources, ProjectAccessPort access,
            ProjectIterationService iterations, WorkItemQueryService items) {
        super(sources, access); this.iterations=Objects.requireNonNull(iterations); this.items=Objects.requireNonNull(items);
    }
    private WorkItemIterationService delegate(TrustedRequestContext actor, ProjectRef project) {
        var resources=resources(actor,project);
        return new WorkItemIterationService(resources.work(),resources.access(),items,iterations);
    }
    @Override public WorkItemIteration get(TrustedRequestContext a, ProjectRef p, WorkItemId i) { return delegate(a,p).get(a,p,i); }
    @Override public WorkItemIteration change(TrustedRequestContext a, ProjectRef p, WorkItemId i, long itemVersion, long linkVersion, UUID request, UUID target, Long targetRevision) { return delegate(a,p).change(a,p,i,itemVersion,linkVersion,request,target,targetRevision); }
    @Override public WorkItemIterationHistoryPage history(TrustedRequestContext a, ProjectRef p, WorkItemId i, Long before, int limit) { return delegate(a,p).history(a,p,i,before,limit); }
    @Override public WorkItemTargetItemsPage references(TrustedRequestContext a, ProjectRef p, UUID target, UUID after, int limit) { return delegate(a,p).references(a,p,target,after,limit); }
    @Override public WorkItemIterationSummary summary(TrustedRequestContext a, ProjectRef p, UUID target) { return delegate(a,p).summary(a,p,target); }
}
