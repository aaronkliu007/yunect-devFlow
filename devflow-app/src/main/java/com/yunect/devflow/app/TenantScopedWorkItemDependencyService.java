package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.workitem.internal.WorkItemDependencyService;
import java.time.LocalDateTime;
import java.util.*;

final class TenantScopedWorkItemDependencyService extends TenantScopedCoreHandoffBase implements WorkItemDependencyPort {
    private final WorkItemQueryService items;
    TenantScopedWorkItemDependencyService(TenantModuleDataSources sources, ProjectAccessPort access, WorkItemQueryService items) {
        super(sources, access);
        this.items = Objects.requireNonNull(items);
    }
    private WorkItemDependencyService delegate(TrustedRequestContext actor, ProjectRef project) {
        var resources = resources(actor, project);
        return new WorkItemDependencyService(resources.work(), resources.access(), items);
    }
    @Override public boolean change(TrustedRequestContext a, ProjectRef p, WorkItemId i, WorkItemId prerequisite, UUID request, boolean add) { return delegate(a,p).change(a,p,i,prerequisite,request,add); }
    @Override public HistoryPage history(TrustedRequestContext a, ProjectRef p, WorkItemId i, LocalDateTime at, UUID request, int limit) { return delegate(a,p).history(a,p,i,at,request,limit); }
    @Override public WorkItemPage list(TrustedRequestContext a, ProjectRef p, WorkItemId i, boolean prerequisites, UUID after, int limit) { return delegate(a,p).list(a,p,i,prerequisites,after,limit); }
    @Override public Map<UUID,Summary> summary(TrustedRequestContext a, ProjectRef p, List<UUID> ids) { return delegate(a,p).summary(a,p,ids); }
}
