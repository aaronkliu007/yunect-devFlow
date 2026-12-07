package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.workitem.internal.WorkItemHierarchyService;
import java.time.LocalDate;
import java.util.*;

final class TenantScopedWorkItemHierarchyService extends TenantScopedCoreHandoffBase implements WorkItemHierarchyPort {
    private final WorkItemQueryService items;
    private final ProjectSubjectEligibilityPort eligibility;
    TenantScopedWorkItemHierarchyService(TenantModuleDataSources sources, ProjectAccessPort access,
            ProjectSubjectEligibilityPort eligibility, WorkItemQueryService items) {
        super(sources, access); this.items = Objects.requireNonNull(items); this.eligibility=Objects.requireNonNull(eligibility);
    }
    private WorkItemHierarchyService delegate(TrustedRequestContext actor, ProjectRef project) {
        var resources = resources(actor, project);
        return new WorkItemHierarchyService(resources.work(), resources.access(), items, eligibility);
    }
    @Override public WorkItemPage roots(TrustedRequestContext a, ProjectRef p, UUID after, int limit) { return delegate(a,p).roots(a,p,after,limit); }
    @Override public WorkItemParent get(TrustedRequestContext a, ProjectRef p, WorkItemId id) { return delegate(a,p).get(a,p,id); }
    @Override public WorkItemView parentDetail(TrustedRequestContext a, ProjectRef p, WorkItemId id) { return delegate(a,p).parentDetail(a,p,id); }
    @Override public ChildCreationReceipt childCreationReceipt(TrustedRequestContext a, ProjectRef p, WorkItemId parent, UUID request) { return delegate(a,p).childCreationReceipt(a,p,parent,request); }
    @Override public WorkItemView createChild(TrustedRequestContext a, ProjectRef p, WorkItemId parent, long version, WorkItemId child, UUID request, String title, WorkItemType type, SubjectRef assignee, LocalDate start, LocalDate due, WorkItemPriority priority) { return delegate(a,p).createChild(a,p,parent,version,child,request,title,type,assignee,start,due,priority); }
    @Override public WorkItemParent change(TrustedRequestContext a, ProjectRef p, WorkItemId id, long version, long link, UUID request, WorkItemId parent) { return delegate(a,p).change(a,p,id,version,link,request,parent); }
    @Override public WorkItemPage children(TrustedRequestContext a, ProjectRef p, WorkItemId parent, UUID after, int limit) { return delegate(a,p).children(a,p,parent,after,limit); }
    @Override public WorkItemHierarchyHistoryPage history(TrustedRequestContext a, ProjectRef p, WorkItemId id, Long before, int limit) { return delegate(a,p).history(a,p,id,before,limit); }
}
